package com.github.tvbox.osc.bean;

class Subtitle {

    var name: String? = null

    var url: String? = null

    var isZip: Boolean = false

    fun getIsZip(): Boolean {
        return isZip
    }

    fun setIsZip(zip: Boolean) {
        isZip = zip
    }

    override fun toString(): String {
        return "Subtitle{" +
                "name='" + name + '\'' +
                ", url='" + url + '\'' +
                ", isZip=" + isZip +
                '}'
    }
}
