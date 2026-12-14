package com.github.tvbox.osc.bean

import android.util.Base64
import com.github.tvbox.osc.util.DefaultConfig

class ParseBean {
    var name: String? = null
    var url: String? = null
        get() = DefaultConfig.checkReplaceProxy(field)
        set(value) { field = value }

    var ext: String? = null
    var type: Int = 0       // 0 普通嗅探 1 json 2 Json扩展 3 聚合
    private var isDefault: Boolean = false

    fun isDefault(): Boolean = isDefault
    fun setDefault(b: Boolean) { isDefault = b }

    fun mixUrl(): String? {
        val extStr = ext
        val urlStr = url
        if (!extStr.isNullOrEmpty() && !urlStr.isNullOrEmpty()) {
            val idx = urlStr.indexOf('?')
            if (idx > 0) {
                val encoded = Base64.encodeToString(
                    extStr.toByteArray(),
                    Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP
                )
                return urlStr.substring(0, idx + 1) + "cat_ext=" + encoded + "&" + urlStr.substring(idx + 1)
            }
        }
        return urlStr
    }
}
