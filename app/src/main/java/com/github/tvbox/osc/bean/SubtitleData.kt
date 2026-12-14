package com.github.tvbox.osc.bean

class SubtitleData {

    @get:JvmName("getIsNew")
    @set:JvmName("setIsNew")
    var isNew: Boolean = false

    var subtitleList: List<Subtitle>? = null

    @get:JvmName("getIsZip")
    @set:JvmName("setIsZip")
    var isZip: Boolean = false

    override fun toString(): String {
        return "SubtitleData{" +
                "isNew='" + isNew + '\'' +
                '}'
    }
}
