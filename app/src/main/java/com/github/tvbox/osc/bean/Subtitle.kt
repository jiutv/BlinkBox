package com.github.tvbox.osc.bean

class Subtitle {
    var name: String? = null
    var url: String? = null
    private var isZip: Boolean = false

    fun getIsZip(): Boolean = isZip
    fun setIsZip(zip: Boolean) { isZip = zip }

    override fun toString(): String =
        "Subtitle{name='$name', url='$url', isZip=$isZip}"
}
