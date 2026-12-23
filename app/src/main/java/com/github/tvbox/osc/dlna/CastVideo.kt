package com.github.tvbox.osc.dlna

open class CastVideo(
    val url: String,
    val name: String,
    headers: HashMap<String, String>?,
    val position: Long
) {
    val headers: HashMap<String, String> = headers ?: HashMap()
}
