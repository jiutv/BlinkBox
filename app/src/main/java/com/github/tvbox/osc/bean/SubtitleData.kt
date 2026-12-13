package com.github.tvbox.osc.bean;

class SubtitleData {

    var isNew: Boolean = false

    var subtitleList: List<Subtitle>? = null

    var isZip: Boolean = false

    fun getIsNew(): Boolean {
        return isNew
    }

    fun setIsNew(isNew: Boolean) {
        this.isNew = isNew
    }

    fun getIsZip(): Boolean {
        return isZip
    }

    fun setIsZip(zip: Boolean) {
        isZip = zip
    }

    override fun toString(): String {
        return "SubtitleData{" +
                "isNew='" + isNew + '\'' +
                '}'
    }
}
