package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk

/** 播放进度存档：为「继续观看」提供时间与进度，只读不参与播放逻辑 */
object PlayProgressStore {

    private const val KEY = "play_progress_v1"
    private const val SEPARATOR = "|"
    private const val MAX_ENTRIES = 30

    data class Entry(val position: Long, val duration: Long, val updatedAt: Long) {
        val ratio: Float
            get() = if (duration <= 0L) 0f else (position.toFloat() / duration).coerceIn(0f, 1f)
    }

    private fun store(): LinkedHashMap<String, String> {
        val raw: String = Hawk.get(KEY, "")
        val map = LinkedHashMap<String, String>()
        if (raw.isEmpty()) return map
        raw.split("\n").forEach { line ->
            val parts = line.split("=")
            if (parts.size == 2 && parts[0].isNotEmpty()) map[parts[0]] = parts[1]
        }
        return map
    }

    private fun key(sourceKey: String?, id: String?): String {
        return "${sourceKey.orEmpty()}$SEPARATOR${id.orEmpty()}"
    }

    fun save(sourceKey: String?, id: String?, position: Long, duration: Long) {
        if (id.isNullOrEmpty() || position <= 0L || duration <= 0L) return
        val map = store()
        map.remove(key(sourceKey, id))
        map[key(sourceKey, id)] = "$position$SEPARATOR$duration$SEPARATOR${System.currentTimeMillis()}"
        while (map.size > MAX_ENTRIES) {
            val oldest = map.keys.firstOrNull() ?: break
            map.remove(oldest)
        }
        Hawk.put(KEY, map.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }

    fun get(sourceKey: String?, id: String?): Entry? {
        val value = store()[key(sourceKey, id)] ?: return null
        val parts = value.split(SEPARATOR)
        if (parts.size < 3) return null
        val position = parts[0].toLongOrNull() ?: return null
        val duration = parts[1].toLongOrNull() ?: return null
        val updatedAt = parts[2].toLongOrNull() ?: 0L
        return Entry(position, duration, updatedAt)
    }

    /** 秒 → mm:ss / hh:mm:ss */
    fun formatTime(millis: Long): String {
        if (millis <= 0L) return "00:00"
        val totalSeconds = millis / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
