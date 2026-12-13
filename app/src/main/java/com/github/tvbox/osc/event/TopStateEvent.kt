package com.github.tvbox.osc.event;

class TopStateEvent(type: Int) {

    @JvmField
    var type: Int = type

    companion object {
        const val TYPE_TOP = 0
    }
}
