package com.github.tvbox.osc.util

import android.text.TextUtils
import com.orhanobut.hawk.Hawk

/**
 * 落雪 JS 音源配置：存音源脚本内容（用户粘贴的 .js），供 MusicJsEngine 直接加载执行。
 * 脚本内容持久化在 Hawk，避免每次导入都要重贴。
 */
object MusicSourceStore {

    private const val KEY_SOURCE_CODE = "music_js_source_code"
    private const val KEY_QUALITY = "music_quality"

    fun hasSource(): Boolean = !code().isNullOrBlank()

    fun code(): String = Hawk.get(KEY_SOURCE_CODE, "") ?: ""

    /** 当前音质档位："128k" / "320k" / "flac" */
    fun quality(): String = Hawk.get(KEY_QUALITY, "320k") ?: "320k"

    fun setQuality(quality: String) {
        Hawk.put(KEY_QUALITY, quality)
    }

    /** 当前音质档位对应的取流优先级（从高到低，逐级回退） */
    fun qualityFallback(): List<String> = when (quality()) {
        "flac" -> listOf("flac", "320k", "128k")
        "320k" -> listOf("320k", "128k")
        else -> listOf("128k")
    }

    /** 直接保存用户粘贴的音源脚本内容 */
    fun setSource(jsCode: String?) {
        Hawk.put(KEY_SOURCE_CODE, jsCode?.trim().orEmpty())
    }

    fun clear() {
        Hawk.put(KEY_SOURCE_CODE, "")
    }
}
