package com.github.tvbox.osc.bean

import java.util.ArrayList

class SourceBean {
    var key: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var name: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var api: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var type: Int = 0           // 0 xml 1 json 3 Spider
    private var searchable: Int = 0
    private var quickSearch: Int = 0
    private var changeable: Int = 1
    var filterable: Int = 0
    var playerUrl: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var ext: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var jar: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var categories: ArrayList<String>? = null
    var playerType: Int = 0      // 1 ijk 2 exo 10 mxplayer -1 以参数设置页面的为准
    var timeout: Int = 0
    var clickSelector: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    var style: String? = null
        get() = field ?: ""
        set(value) { field = safeString(value) }

    fun isSearchable(): Boolean = searchable != 0
    fun setSearchable(v: Int) { searchable = v }

    fun isQuickSearch(): Boolean = quickSearch != 0
    fun setQuickSearch(v: Int) { quickSearch = v }

    fun isChangeable(): Boolean = changeable != 0
    fun setChangeable(v: Int) { changeable = v }

    fun getPlayTimeoutSeconds(): Int =
        if (timeout > 0) timeout.coerceIn(5, 60) else 15

    private fun safeString(value: String?): String = value ?: ""
}
