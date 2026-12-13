package com.github.tvbox.osc.event;

class HistoryStateEvent(type: Int) {

    @JvmField
    var type: Int = type

    companion object {
        const val TYPE_TOP = 0
    }
}
