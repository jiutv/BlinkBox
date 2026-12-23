package com.undcover.freedom.pyramid

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import okhttp3.Headers
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody

/**
 * Uses the app's configured OkHttp stack for Python sites which reject the
 * embedded Python requests TLS/network fingerprint.
 */
class PythonHttp private constructor() {

    private object PreparedClient {
        @JvmField
        val client: OkHttpClient = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    companion object {
        private val JSON: MediaType? = MediaType.parse("application/json; charset=utf-8")

        @JvmStatic
        fun requestPrepared(
            method: String?,
            url: String?,
            headersJson: String?,
            body: String?,
            connectTimeoutMs: Int,
            readTimeoutMs: Int
        ): String {
            return request(method, url, headersJson, body, true, false, connectTimeoutMs, readTimeoutMs)
        }

        @JvmStatic
        fun request(method: String?, url: String?, headersJson: String?, body: String?, followRedirects: Boolean): String {
            return request(method, url, headersJson, body, false, followRedirects, 0, 0)
        }

        private fun request(
            method: String?,
            url: String?,
            headersJson: String?,
            body: String?,
            prepared: Boolean,
            followRedirects: Boolean,
            connectTimeoutMs: Int,
            readTimeoutMs: Int
        ): String {
            var result = JSONObject()
            try {
                val builder = Request.Builder().url(url!!)
                if (headersJson != null && headersJson.isNotEmpty()) {
                    val headers = JSONObject(headersJson)
                    val keys = headers.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        builder.header(key, headers.optString(key))
                    }
                }

                var requestBody: RequestBody? = null
                if (!"GET".equals(method, ignoreCase = true) && !"HEAD".equals(method, ignoreCase = true)) {
                    // Keep the supplied Content-Type for a byte body, including gzip or signed JSON.
                    requestBody = if (prepared) {
                        RequestBody.create(null, Base64.decode(body, Base64.DEFAULT))
                    } else {
                        RequestBody.create(JSON, body ?: "")
                    }
                }
                val request = builder.method(method!!, requestBody).build()
                val client: OkHttpClient
                if (prepared) {
                    client = PreparedClient.client.newBuilder()
                        .connectTimeout(connectTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                        .readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                        .build()
                } else {
                    var baseClient: OkHttpClient = com.github.catvod.net.OkHttp.client()
                    if (!followRedirects) {
                        baseClient = baseClient.newBuilder().followRedirects(false).followSslRedirects(false).build()
                    }
                    client = baseClient
                }
                client.newCall(request).execute().use { response ->
                    result.put("status_code", response.code())
                    val responseBody: ResponseBody? = response.body()
                    if (prepared) {
                        val headers: Headers = response.headers()
                        val responseHeaders = JSONArray()
                        for (i in 0 until headers.size()) {
                            responseHeaders.put(JSONArray().put(headers.name(i)).put(headers.value(i)))
                        }
                        result.put("headers", responseHeaders)
                        result.put("reason", response.message())
                        result.put(
                            "content",
                            if (responseBody == null) "" else Base64.encodeToString(responseBody.bytes(), Base64.NO_WRAP)
                        )
                    } else {
                        val responseHeaders = JSONObject()
                        for (name in response.headers().names()) {
                            responseHeaders.put(name, response.header(name))
                        }
                        result.put("headers", responseHeaders)
                        result.put("text", if (responseBody == null) "" else responseBody.string())
                    }
                }
            } catch (error: Throwable) {
                result = JSONObject()
                try {
                    result.put("error", error.toString())
                    if (prepared && (error is ConnectException || error is UnknownHostException ||
                                error is SSLHandshakeException || error is SSLPeerUnverifiedException)) {
                        result.put("connect_error", true)
                    } else if (prepared && error is SocketTimeoutException) {
                        result.put("timeout", true)
                    }
                } catch (ignored: Exception) {
                }
            }
            return result.toString()
        }
    }
}
