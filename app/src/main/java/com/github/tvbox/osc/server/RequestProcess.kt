package com.github.tvbox.osc.server

import fi.iki.elonen.NanoHTTPD

interface RequestProcess {
    companion object {
        const val KEY_ACTION_PRESSED = 0
        const val KEY_ACTION_DOWN = 1
        const val KEY_ACTION_UP = 2
    }

    fun isRequest(session: NanoHTTPD.IHTTPSession, fileName: String): Boolean

    fun doResponse(
        session: NanoHTTPD.IHTTPSession,
        fileName: String,
        params: Map<String, String>?,
        files: Map<String, String>?
    ): NanoHTTPD.Response
}
