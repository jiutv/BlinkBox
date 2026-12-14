package com.github.tvbox.osc.bean

class SubtitleData {
    var isNew: Boolean? = null
    var subtitleList: List<Subtitle>? = null
    var isZip: Boolean? = null

    override fun toString(): String = "SubtitleData{isNew='$isNew'}"
}
