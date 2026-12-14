package com.github.tvbox.osc.util

import android.graphics.Bitmap
import androidx.annotation.NonNull
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.ProxyRule
import com.github.tvbox.osc.player.danmu.Parser
import com.github.tvbox.osc.picasso.MyOkhttpDownLoader
import com.github.tvbox.osc.util.net.OkProxySelector
import com.github.tvbox.osc.util.net.ProxyAuthenticator
import com.github.tvbox.osc.util.SSL.SSLSocketFactoryCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import com.lzy.okgo.https.HttpsUtils
import com.lzy.okgo.interceptor.HttpLoggingInterceptor
import com.lzy.okgo.model.HttpHeaders
import com.orhanobut.hawk.Hawk
import com.squareup.picasso.Picasso
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.HashSet
import java.util.List
import java.util.Map
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import okhttp3.Cache
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import okhttp3.internal.Version
import xyz.doikki.videoplayer.exo.ExoMediaSourceHelper

class OkGoHelper {

    companion object {
        @JvmField
        @JvmStatic
        val DEFAULT_MILLISECONDS = 20000L

        private val dnsConfigJson = "[" +
                "{\"name\": \"腾讯\", \"url\": \"https://doh.pub/dns-query\"}," +
                "{\"name\": \"阿里\", \"url\": \"https://dns.alidns.com/dns-query\"}," +
                "{\"name\": \"360\", \"url\": \"https://doh.360.cn/dns-query\"}" +
                "]"

        @JvmField
        @JvmStatic
        var ItvClient: OkHttpClient? = null

        private var proxySelector: OkProxySelector? = null
        private var proxyAuthenticator: ProxyAuthenticator? = null

        @Synchronized
        @JvmStatic
        fun proxySelector(): OkProxySelector {
            if (proxySelector == null) proxySelector = OkProxySelector()
            return proxySelector!!
        }

        @Synchronized
        @JvmStatic
        fun proxyAuthenticator(): ProxyAuthenticator {
            if (proxyAuthenticator == null) proxyAuthenticator = ProxyAuthenticator(proxySelector())
            return proxyAuthenticator!!
        }

        @Synchronized
        @JvmStatic
        fun setProxyList(proxyRules: List<ProxyRule>?) {
            proxySelector().clear()
            if (proxyRules != null && !proxyRules.isEmpty()) proxySelector().addAll(proxyRules)
            com.github.catvod.net.OkHttp.reset()
        }

        @JvmStatic
        fun initExoOkHttpClient() {
            val base: OkHttpClient? = defaultClient
            val builder = (if (base != null) base.newBuilder() else OkHttpClient.Builder())
            val loggingInterceptor = HttpLoggingInterceptor("OkExoPlayer")

            if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.BODY)
                loggingInterceptor.setColorLevel(Level.INFO)
            } else {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.NONE)
                loggingInterceptor.setColorLevel(Level.OFF)
            }
            builder.addInterceptor(loggingInterceptor)

            builder.retryOnConnectionFailure(true)
            builder.followRedirects(true)
            builder.followSslRedirects(true)
            builder.proxySelector(proxySelector())
            builder.proxyAuthenticator(proxyAuthenticator())

            try {
                setOkHttpSsl(builder)
            } catch (th: Throwable) {
                th.printStackTrace()
            }

            builder.dns(CustomDns())
            ItvClient = builder.build()

            ExoMediaSourceHelper.getInstance(App.getInstance()).setOkClient(ItvClient)
        }

        @JvmField
        @JvmStatic
        var dnsOverHttps: DnsOverHttps? = null

        @JvmField
        @JvmStatic
        val dnsHttpsList = ArrayList<String>()

        @JvmField
        @JvmStatic
        var is_doh = false

        @JvmField
        @JvmStatic
        var myHosts: Map<String, String>? = null

        @JvmStatic
        fun getDohUrl(type: Int): String {
            var json: String = Hawk.get(HawkConfig.DOH_JSON, "")
            if (json.isEmpty()) json = dnsConfigJson
            val jsonArray = JsonParser.parseString(json).asJsonArray
            if (type >= 1 && type < dnsHttpsList.size) {
                val dnsConfig = jsonArray[type - 1].asJsonObject
                return dnsConfig["url"].asString
            }
            return ""
        }

        @JvmStatic
        fun setDnsList() {
            dnsHttpsList.clear()
            var json: String = Hawk.get(HawkConfig.DOH_JSON, "")
            if (json.isEmpty()) json = dnsConfigJson
            val jsonArray = JsonParser.parseString(json).asJsonArray
            dnsHttpsList.add("关闭")
            for (i in 0 until jsonArray.size()) {
                val dnsConfig = jsonArray[i].asJsonObject
                val name = if (dnsConfig.has("name")) dnsConfig["name"].asString else "Unknown Name"
                dnsHttpsList.add(name)
            }
            if (Hawk.get(HawkConfig.DOH_URL, 0) + 1 > dnsHttpsList.size()) Hawk.put(HawkConfig.DOH_URL, 0)
            myHosts = ApiConfig.get().myHost
        }

        private fun DohIps(ips: JsonArray?): List<InetAddress> {
            val inetAddresses: MutableList<InetAddress> = ArrayList()
            if (ips != null) {
                for (j in 0 until ips.size()) {
                    try {
                        val inetAddress = InetAddress.getByName(ips[j].asString)
                        inetAddresses.add(inetAddress)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            return inetAddresses
        }

        @JvmStatic
        fun initDnsOverHttps() {
            val dohSelector: Int = Hawk.get(HawkConfig.DOH_URL, 0)
            var ips: JsonArray? = null
            try {
                dnsHttpsList.clear()
                dnsHttpsList.add("关闭")
                var json: String = Hawk.get(HawkConfig.DOH_JSON, "")
                if (json.isEmpty()) json = dnsConfigJson
                val jsonArray = JsonParser.parseString(json).asJsonArray
                var selector = dohSelector
                if (selector > jsonArray.size) {
                    Hawk.put(HawkConfig.DOH_URL, 0)
                    selector = 0
                }
                for (i in 0 until jsonArray.size()) {
                    val dnsConfig = jsonArray[i].asJsonObject
                    val name = if (dnsConfig.has("name")) dnsConfig["name"].asString else "Unknown Name"
                    dnsHttpsList.add(name)
                    if (selector == (i + 1)) ips = if (dnsConfig.has("ips")) dnsConfig.getAsJsonArray("ips") else null
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val builder = OkHttpClient.Builder()
            builder.proxySelector(proxySelector())
            builder.proxyAuthenticator(proxyAuthenticator())
            val loggingInterceptor = HttpLoggingInterceptor("OkExoPlayer")
            if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.BODY)
                loggingInterceptor.setColorLevel(Level.INFO)
            } else {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.NONE)
                loggingInterceptor.setColorLevel(Level.OFF)
            }
            builder.addInterceptor(loggingInterceptor)
            try {
                setOkHttpSsl(builder)
            } catch (th: Throwable) {
                th.printStackTrace()
            }
            builder.cache(Cache(File(App.getInstance().cacheDir.absolutePath, "dohcache"), 100 * 1024 * 1024))
            val dohClient = builder.build()
            val dohUrl = getDohUrl(Hawk.get(HawkConfig.DOH_URL, 0))
            dnsOverHttps = DnsOverHttps.Builder().client(dohClient).url(if (dohUrl.isEmpty()) null else HttpUrl.get(dohUrl)).bootstrapDnsHosts(if (ips != null && dohUrl != "https://doh.pub/dns-query") DohIps(ips) else null).build()
        }

        class CustomDns : Dns {
            private var map: ConcurrentHashMap<String, List<InetAddress>>? = null
            private val excludeIps = "2409:8087:6c02:14:100::14,2409:8087:6c02:14:100::18,39.134.108.253,39.134.108.245"

            @NonNull
            override fun lookup(@NonNull hostname: String): List<InetAddress> {
                var hostnameLocal = hostname
                val originalHost = hostname
                var hosts: Map<String, String>? = myHosts
                if (hosts == null) hosts = ApiConfig.get().myHost
                if (hosts != null && hosts.isNotEmpty() && hosts.containsKey(hostnameLocal)) {
                    hostnameLocal = hosts[hostnameLocal]!!
                }
                if (isValidIpAddress(hostnameLocal)) {
                    return Collections.singletonList(InetAddress.getByName(hostnameLocal))
                } else {
                    val dns: Dns = if (dnsOverHttps != null) dnsOverHttps!! else Dns.SYSTEM
                    return dns.lookup(hostnameLocal)
                }
            }

            @Synchronized
            @Throws(UnknownHostException::class)
            fun mapHosts(hosts: Map<String, String>) {
                map = ConcurrentHashMap()
                for ((key, value) in hosts) {
                    if (isValidIpAddress(value)) {
                        map!![key] = Collections.singletonList(InetAddress.getByName(value))
                    } else {
                        map!![key] = getAllByName(value)
                    }
                }
            }

            private fun getAllByName(host: String): List<InetAddress> {
                return try {
                    val allAddresses = InetAddress.getAllByName(host)
                    if (excludeIps.isEmpty()) return Arrays.asList(*allAddresses)
                    val validAddresses: MutableList<InetAddress> = ArrayList()
                    val excludeIpsSet = HashSet<String>()
                    for (ip in excludeIps.split(",")) {
                        excludeIpsSet.add(ip.trim())
                    }
                    for (address in allAddresses) {
                        if (!excludeIpsSet.contains(address.hostAddress)) {
                            validAddresses.add(address)
                        }
                    }
                    validAddresses
                } catch (e: Exception) {
                    ArrayList()
                }
            }

            private fun isValidIpAddress(str: String): Boolean {
                if (str.indexOf('.') > 0) return isValidIPv4(str)
                return str.indexOf(':') > 0
            }

            private fun isValidIPv4(str: String): Boolean {
                val parts = str.split("\\.".toRegex()).toTypedArray()
                if (parts.size != 4) return false
                for (part in parts) {
                    try {
                        java.lang.Integer.parseInt(part)
                    } catch (e: NumberFormatException) {
                        return false
                    }
                }
                return true
            }
        }

        @JvmField
        @JvmStatic
        var defaultClient: OkHttpClient? = null

        @JvmField
        @JvmStatic
        var noRedirectClient: OkHttpClient? = null

        @JvmStatic
        fun getDefaultClient(): OkHttpClient? {
            return defaultClient
        }

        @JvmStatic
        fun getNoRedirectClient(): OkHttpClient? {
            return noRedirectClient
        }

        @JvmStatic
        fun getItvClient(): OkHttpClient? {
            return ItvClient
        }

        @JvmStatic
        fun init() {
            initDnsOverHttps()

            val builder = OkHttpClient.Builder()
            val loggingInterceptor = HttpLoggingInterceptor("OkGo")

            if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.BODY)
                loggingInterceptor.setColorLevel(Level.INFO)
            } else {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.NONE)
                loggingInterceptor.setColorLevel(Level.OFF)
            }

            builder.addInterceptor(loggingInterceptor)

            builder.readTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            builder.writeTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            builder.connectTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)

            builder.dns(CustomDns())
            builder.proxySelector(proxySelector())
            builder.proxyAuthenticator(proxyAuthenticator())
            try {
                setOkHttpSsl(builder)
            } catch (th: Throwable) {
                th.printStackTrace()
            }

            HttpHeaders.setUserAgent(Version.userAgent())

            val okHttpClient = builder.build()
            OkGo.getInstance().okHttpClient = okHttpClient

            defaultClient = okHttpClient

            builder.followRedirects(false)
            builder.followSslRedirects(false)
            noRedirectClient = builder.build()

            initExoOkHttpClient()
            initPicasso(okHttpClient)
        }

        @Synchronized
        @JvmStatic
        fun reloadDns() {
            initDnsOverHttps()

            val builder = OkHttpClient.Builder()
            val loggingInterceptor = HttpLoggingInterceptor("OkGo")

            if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.BODY)
                loggingInterceptor.setColorLevel(Level.INFO)
            } else {
                loggingInterceptor.setPrintLevel(HttpLoggingInterceptor.Level.NONE)
                loggingInterceptor.setColorLevel(Level.OFF)
            }

            builder.addInterceptor(loggingInterceptor)

            builder.readTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            builder.writeTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            builder.connectTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)

            builder.dns(CustomDns())
            builder.proxySelector(proxySelector())
            builder.proxyAuthenticator(proxyAuthenticator())
            try {
                setOkHttpSsl(builder)
            } catch (th: Throwable) {
                th.printStackTrace()
            }

            HttpHeaders.setUserAgent(Version.userAgent())

            val okHttpClient = builder.build()
            OkGo.getInstance().okHttpClient = okHttpClient

            defaultClient = okHttpClient

            builder.followRedirects(false)
            builder.followSslRedirects(false)
            noRedirectClient = builder.build()

            initExoOkHttpClient()
            Parser.resetHttpClient()
            com.github.catvod.net.OkHttp.resetClient()
        }

        @JvmStatic
        fun initPicasso(client: OkHttpClient) {
            client.dispatcher().maxRequestsPerHost = 10
            val downloader = MyOkhttpDownLoader(client)
            val picasso = Picasso.Builder(App.getInstance())
                .downloader(downloader)
                .defaultBitmapConfig(Bitmap.Config.RGB_565)
                .build()
            Picasso.setSingletonInstance(picasso)
        }

        @Synchronized
        private fun setOkHttpSsl(builder: OkHttpClient.Builder) {
            try {
                val trustAllCert = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> {
                        return emptyArray()
                    }
                }
                val sslSocketFactory: SSLSocketFactory = SSLSocketFactoryCompat(trustAllCert)
                builder.sslSocketFactory(sslSocketFactory, trustAllCert)
                builder.hostnameVerifier(HttpsUtils.UnSafeHostnameVerifier)
            } catch (e: Exception) {
                throw RuntimeException(e)
            }
        }
    }
}
