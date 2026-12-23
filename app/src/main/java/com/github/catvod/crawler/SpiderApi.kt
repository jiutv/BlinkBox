package com.github.catvod.crawler

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Base64
import android.view.Surface
import android.view.WindowManager
import com.github.catvod.net.OkHttp
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.server.ControlManager
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

open class SpiderApi {

    open fun getAddress(local: Boolean): String {
        try {
            return ControlManager.get().getAddress(local)
        } catch (th: Throwable) {
            return ""
        }
    }

    open fun getPort(): String {
        try {
            val address = ControlManager.get().getAddress(true)
            val idx = address.lastIndexOf(":")
            return if (idx >= 0) address.substring(idx + 1).replace("/", "") else ""
        } catch (th: Throwable) {
            return ""
        }
    }

    open fun log(msg: String?) {
        try {
            SpiderDebug.log(msg)
        } catch (ignored: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    open fun getScreenOrientation(): Int {
        try {
            val activity = App.getInstance().getCurrentActivity()
            val context: Context = activity ?: App.getInstance()
            val orientation = context.resources.configuration.orientation
            var rotation = Surface.ROTATION_0
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (windowManager != null) {
                val display = windowManager.defaultDisplay
                if (display != null) {
                    rotation = display.rotation
                }
            }
            if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                return ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                return if (rotation == Surface.ROTATION_90) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            }
            return ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } catch (th: Throwable) {
            return ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    open fun multiReq(array: JsonArray?): String {
        try {
            if (array == null || array.size() == 0) return ""
            val executor = Executors.newFixedThreadPool(minOf(array.size(), 6))
            val futures = ArrayList<Future<String>>()
            for (element in array) {
                if (!element.isJsonObject) continue
                val obj = element.asJsonObject
                futures.add(executor.submit(Callable { request(obj) }))
            }
            val result = JsonArray()
            for (future in futures) result.add(toResult(future.get()))
            executor.shutdown()
            return result.toString()
        } catch (th: Throwable) {
            return ""
        }
    }

    open fun webParse(url: String?, flag: String?): String {
        try {
            if (url == null || url.isEmpty()) return ""
            val encoded = Base64.encodeToString(url.toByteArray(Charsets.UTF_8), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP)
            return "proxy://go=SuperParse&flag=" + (flag ?: "") + "&url=" + encoded
        } catch (th: Throwable) {
            return ""
        }
    }

    companion object {
        private fun request(obj: JsonObject): String {
            try {
                val url = string(obj, "url")
                if (url.isEmpty()) return ""
                val method = string(obj, "method")
                val headerMap = headers(obj.get("headers"))
                val builder = Request.Builder().url(url).headers(headerMap)
                if (method.equals("POST", ignoreCase = true)) builder.post(body(obj))
                val client = OkHttp.client()
                return client.newCall(builder.build()).execute().use { response ->
                    response.body()?.string() ?: ""
                }
            } catch (th: Throwable) {
                return ""
            }
        }

        private fun toResult(text: String?): JsonElement {
            if (text == null) return JsonPrimitive("")
            try {
                val trim = text.trim()
                if (trim.startsWith("{") || trim.startsWith("[")) {
                    return JsonParser.parseString(trim)
                }
            } catch (ignored: Throwable) {
            }
            return JsonPrimitive(text)
        }

        private fun body(obj: JsonObject): RequestBody {
            val data: JsonElement? = obj.get("data")
            if (data == null) return RequestBody.create(null, "")
            if (data.isJsonNull) return RequestBody.create(null, "")
            val postType = string(obj, "postType")
            if (postType.equals("form", ignoreCase = true) && data.isJsonObject) {
                val builder = FormBody.Builder()
                for (entry in data.asJsonObject.entrySet()) {
                    builder.add(entry.key, entry.value.asString)
                }
                return builder.build()
            }
            return RequestBody.create(null, if (data.isJsonPrimitive) data.asString else data.toString())
        }

        private fun headers(element: JsonElement?): Headers {
            try {
                if (element == null) return Headers.Builder().build()
                if (element.isJsonNull || !element.isJsonObject) return Headers.Builder().build()
                val map = HashMap<String, String>()
                for (entry in element.asJsonObject.entrySet()) {
                    map[entry.key] = entry.value.asString
                }
                return Headers.of(map)
            } catch (th: Throwable) {
                return Headers.Builder().build()
            }
        }

        private fun string(obj: JsonObject, key: String): String {
            val element = obj.get(key)
            if (element == null) return ""
            if (element.isJsonNull) return ""
            return element.asString
        }
    }
}
