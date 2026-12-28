package com.github.tvbox.osc.util

import android.text.TextUtils
import com.orhanobut.hawk.Hawk

/**
 * 落雪 JS 音源配置：存音源脚本内容（用户粘贴的 .js），供 MusicJsEngine 直接加载执行。
 * 脚本内容持久化在 Hawk，避免每次导入都要重贴。
 */
object MusicSourceStore {

    private const val KEY_SOURCE_CODE = "music_js_source_code"

    fun hasSource(): Boolean = !code().isNullOrBlank()

    fun code(): String = Hawk.get(KEY_SOURCE_CODE, "") ?: ""

    /** 直接保存用户粘贴的音源脚本内容 */
    fun setSource(jsCode: String?) {
        Hawk.put(KEY_SOURCE_CODE, jsCode?.trim().orEmpty())
    }

    fun clear() {
        Hawk.put(KEY_SOURCE_CODE, "")
    }
}
