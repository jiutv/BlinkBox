package com.github.catvod.net

import androidx.collection.ArrayMap
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.SSL.SSLSocketFactoryCompat
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.X509TrustManager
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response

open class OkHttp {

    companion object {
        private val TIMEOUT: Long = TimeUnit.SECONDS.toMillis(30)
        private var dnsInstance: OkDns? = null
        private var clientInstance: OkHttpClient? = null

        @Synchronized
        @JvmStatic
        fun dns(): OkDns {
            if (dnsInstance == null) dnsInstance = OkDns()
            return dnsInstance!!
        }

        @Synchronized
        @JvmStatic
        fun client(): OkHttpClient {
            if (clientInstance != null) return clientInstance!!
            val base = OkGoHelper.getDefaultClient()
            if (base != null) {
                clientInstance = base.newBuilder().dns(dns()).build()
                return clientInstance!!
            }
            val builder = OkHttpClient.Builder()
                .dns(dns())
                .proxySelector(OkGoHelper.proxySelector())
                .proxyAuthenticator(OkGoHelper.proxyAuthenticator())
                .connectTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .writeTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .addInterceptor(com.github.tvbox.osc.util.ProbeRequestRecorder.interceptor())
            setOkHttpSsl(builder)
            clientInstance = builder.build()
            return clientInstance!!
        }

        @JvmStatic
        fun player(): OkHttpClient {
            return client()
        }

        @JvmStatic
        fun client(timeout: Long): OkHttpClient {
            return client().newBuilder()
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .writeTimeout(timeout, TimeUnit.MILLISECONDS)
                .build()
        }

        @JvmStatic
        fun noRedirect(): OkHttpClient {
            return noRedirect(TIMEOUT)
        }

        @JvmStatic
        fun noRedirect(timeout: Long): OkHttpClient {
            val base = OkGoHelper.getNoRedirectClient() ?: client()
            return base.newBuilder()
                .dns(dns())
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .writeTimeout(timeout, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        @Synchronized
        @JvmStatic
        fun reset() {
            clientInstance = null
            dnsInstance = null
        }

        @Synchronized
        @JvmStatic
        fun resetClient() {
            clientInstance = null
        }

        @JvmStatic
        fun client(redirect: Boolean, timeout: Long): OkHttpClient {
            return if (redirect) client(timeout) else noRedirect(timeout)
        }

        @JvmStatic
        fun string(url: String?): String {
            if (url == null || !url.startsWith("http")) return ""
            return try {
                newCall(url).execute().use { res -> res.body()?.string() ?: "" }
            } catch (e: Exception) {
                e.printStackTrace()
                ""
            }
        }

        @JvmStatic
        fun string(url: String?, timeout: Long): String {
            if (url == null || !url.startsWith("http")) return ""
            return try {
                newCall(client(timeout), url).execute().use { res -> res.body()?.string() ?: "" }
            } catch (e: Exception) {
                e.printStackTrace()
                ""
            }
        }

        @JvmStatic
        fun string(url: String?, headers: Map<String, String>?): String {
            if (url == null || !url.startsWith("http")) return ""
            return try {
                newCall(url, headers).execute().use { res -> res.body()?.string() ?: "" }
            } catch (e: Exception) {
                e.printStackTrace()
                ""
            }
        }

        @JvmStatic
        fun newCall(url: String?): Call {
            return client().newCall(Request.Builder().url(url).build())
        }

        @JvmStatic
        fun newCall(url: String?, tag: String?): Call {
            return client().newCall(Request.Builder().url(url).tag(tag).build())
        }

        @JvmStatic
        fun newCall(client: OkHttpClient, url: String?): Call {
            return client.newCall(Request.Builder().url(url).build())
        }

        @JvmStatic
        fun newCall(client: OkHttpClient, url: String?, tag: String?): Call {
            return client.newCall(Request.Builder().url(url).tag(tag).build())
        }

        @JvmStatic
        fun newCall(url: String?, headers: Map<String, String>?): Call {
            return client().newCall(Request.Builder().url(url).headers(toHeaders(headers)).build())
        }

        @JvmStatic
        fun newCall(url: String?, headers: Map<String, String>?, params: ArrayMap<String, String>?): Call {
            return client().newCall(Request.Builder().url(buildUrl(url, params)).headers(toHeaders(headers)).build())
        }

        @JvmStatic
        fun newCall(url: String?, headers: Map<String, String>?, body: RequestBody?): Call {
            return client().newCall(Request.Builder().url(url).headers(toHeaders(headers)).post(body).build())
        }

        @JvmStatic
        fun newCall(url: String?, body: RequestBody?, tag: String?): Call {
            return client().newCall(Request.Builder().url(url).post(body).tag(tag).build())
        }

        @JvmStatic
        fun newCall(client: OkHttpClient, url: String?, body: RequestBody?): Call {
            return client.newCall(Request.Builder().url(url).post(body).build())
        }

        @JvmStatic
        fun cancel(tag: String?) {
            cancel(client(), tag)
        }

        @JvmStatic
        fun cancel(client: OkHttpClient?, tag: String?) {
            if (client == null || tag == null) return
            for (call in client.dispatcher().queuedCalls()) if (tag == call.request().tag()) call.cancel()
            for (call in client.dispatcher().runningCalls()) if (tag == call.request().tag()) call.cancel()
        }

        @JvmStatic
        fun cancelAll() {
            cancelAll(client())
        }

        @JvmStatic
        fun cancelAll(client: OkHttpClient?) {
            if (client != null) client.dispatcher().cancelAll()
        }

        @JvmStatic
        fun toBody(params: ArrayMap<String, String>?): FormBody {
            val body = FormBody.Builder()
            if (params != null) {
                for (entry in params.entries) {
                    body.add(entry.key, entry.value)
                }
            }
            return body.build()
        }

        private fun toHeaders(headers: Map<String, String>?): Headers {
            return if (headers == null) Headers.Builder().build() else Headers.of(headers)
        }

        private fun setOkHttpSsl(builder: OkHttpClient.Builder) {
            try {
                val sslSocketFactory = SSLSocketFactoryCompat(TRUST_ALL_CERT)
                builder.sslSocketFactory(sslSocketFactory, TRUST_ALL_CERT)
                builder.hostnameVerifier { hostname, session -> true }
            } catch (ignored: Throwable) {
            }
        }

        private val TRUST_ALL_CERT: X509TrustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> {
                return emptyArray()
            }
        }

        private fun buildUrl(url: String?, params: ArrayMap<String, String>?): HttpUrl {
            val builder = HttpUrl.parse(url)!!.newBuilder()
            if (params != null) {
                for (entry in params.entries) {
                    builder.addQueryParameter(entry.key, entry.value)
                }
            }
            return builder.build()
        }
    }
}
