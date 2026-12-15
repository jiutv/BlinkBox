package com.github.tvbox.osc.server

import fi.iki.elonen.NanoHTTPD

/**
 * @author pj567
 * @date :2021/1/5
 * @description: 响应按键和输入
 */

class InputRequestProcess(
    private val remoteServer: RemoteServer
) : RequestProcess {

    override fun isRequest(session: NanoHTTPD.IHTTPSession, fileName: String): Boolean {
        if (session.method == NanoHTTPD.Method.POST) {
            return when (fileName) {
                "/action" -> true
                else -> false
            }
        }
        return false
    }

    override fun doResponse(
        session: NanoHTTPD.IHTTPSession,
        fileName: String,
        params: Map<String, String>,
        files: Map<String, String>
    ): NanoHTTPD.Response {
        val mDataReceiver = remoteServer.dataReceiver
        return when (fileName) {
            "/action" -> {
                if (params["do"] != null && mDataReceiver != null) {
                    val action = params["do"]!!.trim()
                    when (action) {
                        "search" -> mDataReceiver.onTextReceived(params["word"]!!.trim())
                        "api" -> mDataReceiver.onApiReceived(params["url"]!!.trim())
                        "liveApi" -> mDataReceiver.onLiveApiReceived(params["url"]!!.trim())
                        "danmuApi" -> mDataReceiver.onDanmuApiReceived(params["url"]!!.trim())
                        "push" -> {
                            val url = params["url"]
                            if (!url.isNullOrBlank()) mDataReceiver.onPushReceived(url.trim())
                        }
                    }
                }
                RemoteServer.createPlainTextResponse(NanoHTTPD.Response.Status.OK, "ok")
            }
            else -> RemoteServer.createPlainTextResponse(
                NanoHTTPD.Response.Status.NOT_FOUND,
                "Error 404, file not found."
            )
        }
    }
}
