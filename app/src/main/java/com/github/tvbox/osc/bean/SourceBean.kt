package com.github.tvbox.osc.bean;

import java.util.ArrayList

class SourceBean {
    var key: String = ""

    var name: String = ""

    var api: String = ""

    var type = 0 // 0 xml 1 json 3 Spider

    private var searchable = 0 // 是否可搜索

    private var quickSearch = 0 // 是否可以快速搜索

    private var changeable = 1

    var filterable = 0 // 是否可以站点选择

    var playerUrl: String = "" // 站点解析Url

    var ext: String = "" // 扩展数据

    var jar: String = "" // 自定义jar

    var categories: ArrayList<String>? = null // 分类&排序

    var playerType = 0 // 1 ijk 2 exo 10 mxplayer -1 以参数设置页面的为准

    var timeout = 0 // 站点播放信息获取超时，单位秒

    var clickSelector: String = "" // 需要点击播放的嗅探站点selector   ddrk.me;#id

    var style: String = "" // 展示风格

    val isSearchable: Boolean
        get() = searchable != 0

    fun setSearchable(searchable: Int) {
        this.searchable = searchable
    }

    val isQuickSearch: Boolean
        get() = quickSearch != 0

    fun setQuickSearch(quickSearch: Int) {
        this.quickSearch = quickSearch
    }

    val isChangeable: Boolean
        get() = changeable != 0

    fun setChangeable(changeable: Int) {
        this.changeable = changeable
    }

    fun getPlayTimeoutSeconds(): Int {
        return if (timeout > 0) Math.max(5, Math.min(60, timeout)) else 15
    }
}
