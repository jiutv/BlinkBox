package com.github.tvbox.osc.server

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import java.io.IOException

class RawRequestProcess(
    private val mContext: Context,
    private val fileName: String,
    private val resourceId: Int,
    private val mimeType: String
) : RequestProcess {

    override fun isRequest(session: NanoHTTPD.IHTTPSession, fileName: String): Boolean {
        return session.method == NanoHTTPD.Method.GET && this.fileName.equals(fileName, ignoreCase = true)
    }

    override fun doResponse(
        session: NanoHTTPD.IHTTPSession,
        fileName: String,
        params: Map<String, String>?,
        files: Map<String, String>?
    ): NanoHTTPD.Response {
        val inputStream = mContext.resources.openRawResource(resourceId)
        try {
            return NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                mimeType + "; charset=utf-8",
                inputStream,
                inputStream.available().toLong()
            )
        } catch (IOExc: IOException) {
            return RemoteServer.createPlainTextResponse(
                NanoHTTPD.Response.Status.INTERNAL_ERROR,
                "SERVER INTERNAL ERROR: IOException: " + IOExc.message
            )
        }
    }
}
