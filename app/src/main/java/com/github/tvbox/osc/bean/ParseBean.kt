package com.github.tvbox.osc.bean;

import android.util.Base64
import com.github.tvbox.osc.util.DefaultConfig

/**
 * @author pj567
 * @date :2021/3/8
 * @description:
 */
class ParseBean {

    var name: String = ""

    private var urlValue: String? = null

    var url: String
        get() = DefaultConfig.checkReplaceProxy(urlValue)
        set(value) {
            urlValue = value
        }

    var ext: String = ""

    var type = 0 // 0 普通嗅探 1 json 2 Json扩展 3 聚合

    var isDefault: Boolean = false

    fun mixUrl(): String {
        val raw = urlValue ?: ""
        if (!ext.isEmpty()) {
            val idx = raw.indexOf("?")
            if (idx > 0) {
                return raw.substring(0, idx + 1) + "cat_ext=" + Base64.encodeToString(
                    ext.toByteArray(),
                    Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP
                ) + "&" + raw.substring(idx + 1)
            }
        }
        return raw
    }
}
