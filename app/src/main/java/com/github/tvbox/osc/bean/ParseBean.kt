package com.github.tvbox.osc.bean

import android.util.Base64
import com.github.tvbox.osc.util.DefaultConfig

/**
 * @author pj567
 * @date :2021/3/8
 * @description:
 */
class ParseBean {

    var name: String = ""

    private var urlRaw: String? = null

    var url: String?
        get() = urlRaw?.let { DefaultConfig.checkReplaceProxy(it) }
        set(value) {
            urlRaw = value
        }

    var ext: String? = null

    var type: Int = 0

    var isDefault: Boolean = false

    fun mixUrl(): String {
        val extVal = ext
        val urlVal = urlRaw
        if (extVal != null && extVal.isNotEmpty() && urlVal != null) {
            val idx = urlVal.indexOf("?")
            if (idx > 0) {
                return urlVal.substring(0, idx + 1) + "cat_ext=" +
                        Base64.encodeToString(
                            extVal.toByteArray(),
                            Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP
                        ) + "&" + urlVal.substring(idx + 1)
            }
        }
        return urlVal ?: ""
    }
}
