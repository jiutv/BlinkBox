package com.github.tvbox.osc.player.music

import com.github.tvbox.osc.util.MusicSourceStore

/**
 * 音源引擎池：同一份 JS 脚本只初始化一次（落雪也是加载一次后一直复用）。
 * 搜索、切歌、预解析都走同一个 QuickJS 实例，避免每次都重新初始化脚本导致切歌要等好几秒。
 */
object MusicEnginePool {

    private val engines = HashMap<String, MusicJsEngine>()

    @Synchronized
    fun get(source: MusicSourceStore.MusicSource): MusicJsEngine {
        engines[source.id]?.let { return it }
        val engine = MusicJsEngine(source.code)
        engines[source.id] = engine
        return engine
    }

    /** 音源增删后清理缓存，下次重新加载脚本 */
    @Synchronized
    fun clear() {
        engines.values.forEach { it.destroy() }
        engines.clear()
    }
}
