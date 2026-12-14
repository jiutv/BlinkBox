package com.github.tvbox.osc.bean

class SubtitleData {

    @get:JvmName("getIsNew")
    var isNew: Boolean = false

    var subtitleList: List<Subtitle>? = null

    @get:JvmName("getIsZip")
    var isZip: Boolean = false

    override fun toString(): String {
        return "SubtitleData{" +
                "isNew='" + isNew + '\'' +
                '}'
    }
}
