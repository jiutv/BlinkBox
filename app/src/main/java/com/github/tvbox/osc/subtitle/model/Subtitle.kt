package com.github.tvbox.osc.subtitle.model

class Subtitle {

    var style: Style? = null
    var region: Region? = null

    var start: Time? = null
    var end: Time? = null

    var content: String = ""
    var lines: MutableList<Subtitle>? = null
    var lyricCurrent: Boolean = false
}
