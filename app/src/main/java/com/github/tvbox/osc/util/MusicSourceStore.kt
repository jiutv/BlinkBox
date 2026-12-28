package com.github.tvbox.osc.util

import com.github.tvbox.osc.player.music.MusicEnginePool
import com.orhanobut.hawk.Hawk

/**
 * 落雪 JS 音源配置：支持多个音源脚本（用户粘贴的 .js），供 MusicJsEngine 直接加载执行。
 * 音源列表持久化在 Hawk，搜索时合并所有源结果，播放时按源顺序回退取流。
 */
object MusicSourceStore {

    private const val KEY_SOURCES = "music_js_sources_v2"
    private const val KEY_QUALITY = "music_quality"
    // 兼容旧版单源数据：首次启动把旧 KEY_SOURCE_CODE 迁移进列表
    private const val KEY_SOURCE_CODE_LEGACY = "music_js_source_code"

    data class MusicSource(
        val id: String,
        val name: String,
        val code: String
    )

    fun sources(): List<MusicSource> {
        val list: List<MusicSource> = Hawk.get(KEY_SOURCES, emptyList()) ?: emptyList()
        if (list.isNotEmpty()) {
            // 老数据里的占位名（默认音源 / 音源N / 空名）用脚本头部的 @name 修正
            val normalized = list.map { source ->
                if (isPlaceholderName(source.name)) {
                    val parsed = scriptName(source.code)
                    if (parsed.isNotEmpty()) source.copy(name = parsed) else source
                } else {
                    source
                }
            }
            if (normalized != list) Hawk.put(KEY_SOURCES, normalized)
            return normalized
        }
        // 首次迁移：把旧的单源脚本搬进列表，名字优先取脚本自身的 @name
        val legacy = Hawk.get(KEY_SOURCE_CODE_LEGACY, "") ?: ""
        if (legacy.isNotBlank()) {
            val migrated = listOf(
                MusicSource("legacy", scriptName(legacy).ifBlank { "旧版导入音源" }, legacy)
            )
            Hawk.put(KEY_SOURCES, migrated)
            return migrated
        }
        return emptyList()
    }

    private fun isPlaceholderName(name: String): Boolean =
        name.isBlank() || name == "默认音源" || name.matches(Regex("音源\\d+"))

    /** 从落雪脚本头部注释里解析 @name */
    private fun scriptName(code: String): String {
        val match = Regex("@name\\s+([^\\r\\n*]+)").find(code) ?: return ""
        return match.groupValues[1].trim()
    }

    fun hasSource(): Boolean = sources().isNotEmpty()

    /** 兼容旧调用：返回第一个音源的脚本 */
    fun code(): String = sources().firstOrNull()?.code ?: ""

    fun addSource(name: String, jsCode: String) {
        val code = jsCode.trim()
        if (code.isEmpty()) return
        val list = sources().toMutableList()
        val id = "src_" + System.currentTimeMillis()
        val finalName = name.trim().ifBlank { scriptName(code) }
            .ifBlank { "音源" + (list.size + 1) }
        list.add(MusicSource(id, finalName, code))
        Hawk.put(KEY_SOURCES, list)
        MusicEnginePool.clear()
    }

    fun removeSource(id: String) {
        val list = sources().filterNot { it.id == id }
        Hawk.put(KEY_SOURCES, list)
        MusicEnginePool.clear()
    }

    // ---- 音质档位："128k" / "320k" / "flac" / "flac24bit" ----
    fun quality(): String = Hawk.get(KEY_QUALITY, "320k") ?: "320k"

    fun setQuality(quality: String) {
        Hawk.put(KEY_QUALITY, quality)
    }

    /** 当前音质档位对应的取流优先级（从高到低，逐级回退） */
    fun qualityFallback(): List<String> = when (quality()) {
        "flac24bit" -> listOf("flac24bit", "flac", "320k", "128k")
        "flac" -> listOf("flac", "320k", "128k")
        "320k" -> listOf("320k", "128k")
        else -> listOf("128k")
    }

    // ---- 自动跳过无法播放的歌曲：播放出错时自动切下一首 ----
    private const val KEY_AUTO_SKIP = "music_auto_skip_bad_song"

    fun autoSkipBadSong(): Boolean = Hawk.get(KEY_AUTO_SKIP, true) ?: true

    fun setAutoSkipBadSong(enabled: Boolean) {
        Hawk.put(KEY_AUTO_SKIP, enabled)
    }

    // ---- 搜索历史：最近 10 条，新搜索置顶，去重 ----
    private const val KEY_SEARCH_HISTORY = "music_search_history"

    fun searchHistory(): List<String> = Hawk.get(KEY_SEARCH_HISTORY, emptyList()) ?: emptyList()

    fun addSearchHistory(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) return
        val list = searchHistory().filterNot { it.equals(word, ignoreCase = true) }.toMutableList()
        list.add(0, word)
        Hawk.put(KEY_SEARCH_HISTORY, list.take(10))
    }

    fun clearSearchHistory() {
        Hawk.put(KEY_SEARCH_HISTORY, emptyList<String>())
    }
}
