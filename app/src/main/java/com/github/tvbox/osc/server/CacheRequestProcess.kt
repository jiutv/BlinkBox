package com.github.tvbox.osc.server

import android.text.TextUtils
import com.orhanobut.hawk.Hawk
import fi.iki.elonen.NanoHTTPD
import java.util.HashMap
import java.util.Map

class CacheRequestProcess : RequestProcess {

    override fun isRequest(session: NanoHTTPD.IHTTPSession, fileName: String): Boolean {
        return fileName.startsWith("/cache")
    }

    override fun doResponse(
        session: NanoHTTPD.IHTTPSession,
        fileName: String,
        params: Map<String, String>?,
        files: Map<String, String>?
    ): NanoHTTPD.Response {
        val mutableParams: MutableMap<String, String> = HashMap()
        params?.forEach { (k, v) -> mutableParams[k] = v }
        files?.forEach { (k, v) -> mutableParams[k] = v }
        if (mutableParams.isEmpty()) {
            session.parms.forEach { (k, v) -> mutableParams[k] = v }
        }
        val action = mutableParams["do"]
        val key = mutableParams["key"]
        if (TextUtils.isEmpty(key)) return RemoteServer.createPlainTextResponse(
            NanoHTTPD.Response.Status.OK, ""
        )
        val cacheKey = getKey(mutableParams["rule"], key!!)
        if ("get" == action) return RemoteServer.createPlainTextResponse(
            NanoHTTPD.Response.Status.OK, Hawk.get(cacheKey, "")
        )
        if ("set" == action) {
            val value = mutableParams["value"]
            Hawk.put(cacheKey, value ?: "")
        }
        if ("del" == action) Hawk.delete(cacheKey)
        return RemoteServer.createPlainTextResponse(NanoHTTPD.Response.Status.OK, "OK")
    }

    private fun getKey(rule: String?, key: String): String {
        return "cache_" + (if (TextUtils.isEmpty(rule)) "" else rule + "_") + key
    }
}
