package com.github.tvbox.osc.event

class ServerEvent(var type: Int, var obj: Any? = null) {
    companion object {
        const val SERVER_SUCCESS = 0
        const val SERVER_CONNECTION = 1
        const val SERVER_SEARCH = 2
    }
}
