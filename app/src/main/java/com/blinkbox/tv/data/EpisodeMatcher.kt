package com.blinkbox.tv.data

import java.util.Locale
import java.util.regex.Pattern

/**
 * 换线/换源时在不同线路的集列表里定位“同一集”。
 * 同名优先，其次集号，最后才回退到原下标，避免各站命名差异导致串集。
 */
object EpisodeMatcher {

    /** 返回匹配到的下标；完全匹配不到时返回 -1。 */
    fun findSameEpisodeIndex(currentName: String?, targetNames: List<String>): Int {
        if (targetNames.isEmpty()) return -1
        if (targetNames.size == 1) return 0
        val current = currentName?.trim().orEmpty()
        if (current.isEmpty()) return -1
        val currentEpisode = episodeNumber(current)
        var matched = -1
        var best = 0
        targetNames.forEachIndexed { index, name ->
            val score = score(current, currentEpisode, name)
            if (score > best) {
                best = score
                matched = index
            }
        }
        return matched
    }

    /** 返回可用的目标下标：匹配不到时退回 [fallbackIndex]，并夹在列表范围内。 */
    fun indexOfSameEpisode(currentName: String?, targetNames: List<String>, fallbackIndex: Int): Int {
        if (targetNames.isEmpty()) return 0
        if (targetNames.size == 1) return 0
        val matched = findSameEpisodeIndex(currentName, targetNames)
        if (matched >= 0) return matched
        return fallbackIndex.coerceIn(0, targetNames.lastIndex)
    }

    fun score(currentName: String?, currentEpisode: Int?, targetName: String?): Int {
        if (currentName.isNullOrEmpty() || targetName.isNullOrEmpty()) return 0
        if (targetName.equals(currentName, ignoreCase = true)) return 100
        if (currentEpisode != null && currentEpisode >= 0 && episodeNumber(targetName) == currentEpisode) {
            return 80
        }
        val currentLower = currentName.lowercase(Locale.ROOT)
        val targetLower = targetName.lowercase(Locale.ROOT)
        if (currentEpisode == null && currentLower.length >= 2 && targetLower.contains(currentLower)) return 70
        if (currentEpisode == null && targetLower.length >= 2 && currentLower.contains(targetLower)) return 60
        return 0
    }

    fun episodeNumber(name: String?): Int? {
        val raw = name?.trim().orEmpty()
        if (raw.isEmpty()) return null
        Regex("第([零〇一二三四五六七八九十百]+)[集话期]").find(raw)?.let { match ->
            chineseNumber(match.groupValues[1])?.let { return it }
        }
        val cleaned = raw
            .replace(Regex("\\[.*?]|\\(.*?\\)"), "")
            .replace(Regex("\\b(19|20)\\d{2}\\b"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("2160p|1080p|720p|480p|4k|h26[45]|x26[45]|mp4"), "")
        val matcher = Pattern.compile("(?i)(?:ep|第|e|[-.\\s])\\s?(\\d{1,4})").matcher(cleaned)
        if (matcher.find()) return matcher.group(1)?.toIntOrNull()
        return Regex("\\d{1,4}").find(cleaned)?.value?.toIntOrNull()
    }

    private fun chineseNumber(raw: String): Int? {
        var total = 0
        var number = 0
        for (ch in raw) {
            when (ch) {
                '零', '〇' -> number = 0
                '一' -> number = 1
                '二', '两' -> number = 2
                '三' -> number = 3
                '四' -> number = 4
                '五' -> number = 5
                '六' -> number = 6
                '七' -> number = 7
                '八' -> number = 8
                '九' -> number = 9
                '十' -> {
                    total += (if (number == 0) 1 else number) * 10
                    number = 0
                }
                '百' -> {
                    total += (if (number == 0) 1 else number) * 100
                    number = 0
                }
                else -> return null
            }
        }
        return total + number
    }
}
