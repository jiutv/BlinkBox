package com.github.tvbox.osc.player

open class TrackInfoBean {
    @JvmField
    var trackId: Int = 0

    @JvmField
    var renderId: Int = 0

    @JvmField
    var trackGroupId: Int = 0

    @JvmField
    var name: String = ""

    @JvmField
    var language: String? = null

    @JvmField
    var groupIndex: Int = 0

    @JvmField
    var index: Int = 0

    @JvmField
    var selected: Boolean = false

    @JvmField
    var bitmapSubtitle: Boolean = false
}
