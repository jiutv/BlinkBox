package com.github.tvbox.osc.event

/**
 * @author pj567
 * @date :2020/12/21
 * @description:
 */
class HistoryStateEvent {
    @JvmField
    var type: Int = 0

    constructor(type: Int) {
        this.type = type
    }

    companion object {
        const val TYPE_TOP = 0
    }
}
