package com.github.tvbox.osc.util

import android.graphics.Bitmap
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.ProxyRule
import com.github.tvbox.osc.picasso.MyOkhttpDownLoader
import com.github.tvbox.osc.player.danmu.Parser
import com.github.tvbox.osc.util.SSL.SSLSocketFactoryCompat
import com.github.tvbox.osc.util.net.OkProxySelector
import com.github.tvbox.osc.util.net.ProxyAuthenticator
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import com.lzy.okgo.https.HttpsUtils
import com.lzy.okgo.interceptor.HttpLoggingInterceptor
import com.lzy.okgo.model.HttpHeaders
import com.orhanobut.hawk.Hawk
import com.squareup.picasso.Picasso
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import okhttp3.internal.Version
import java.io.File
import java.net.InetAddress
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import xyz.doikki.videoplayer.exo.ExoMediaSourceHelper

object OkGoHelper {
    @JvmField
    val DEFAULT_MILLISECONDS: Long = 20000 // 默认的超时时间

    // 内置doh json
    private val dnsConfigJson = "[" +
            "{\"name\": \"腾讯\", \"url\": \"https://doh.pub/dns-query\"}," +
            "{\"name\": \"阿里\", \"url\": \"https://dns.alidns.com/dns-query\"}," +
            "{\"name\": \"360\", \"url\": \"https://doh.360.cn/dns-query\"}" +
            "]"

    @JvmField
    var ItvClient: OkHttpClient? = null
    private var proxySelectorInstance: OkProxySelector? = null
    private var proxyAuthenticatorInstance: ProxyAuthenticator? = null

    @JvmStatic
    @Synchronized
    fun proxySelector(): OkProxySelector {
        if (proxySelectorInstance == null) proxySelectorInstance = OkProxySelector()
        return proxySelectorInstance!!
    }

    @JvmStatic
    @Synchronized
    fun proxyAuthenticator(): ProxyAuthenticator {
        if (proxyAuthenticatorInstance == null) proxyAuthenticatorInstance = ProxyAuthenticator(proxySelector())
        return proxyAuthenticatorInstance!!
    }

    @JvmStatic
    @Synchronized
    fun setProxyList(proxyRules: List<ProxyRule>?) {
        proxySelector().clear()
        if (proxyRules != null && proxyRules.isNotEmpty()) proxySelector().addAll(proxyRules)
        com.github.catvod.net.OkHttp.reset()
    }

    private fun initExoOkHttpClient() {
        val base = defaultClientInstance
        val builder = base?.newBuilder() ?: OkHttpClient.Builder()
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
        val client = builder.build()
        ItvClient = client

        ExoMediaSourceHelper.getInstance(App.getInstance()).setOkClient(client)
    }

    @JvmField
    var dnsOverHttps: DnsOverHttps? = null

    @JvmField
    val dnsHttpsList = ArrayList<String>()

    @JvmField
    var is_doh = false

    @JvmField
    var myHosts: Map<String, String>? = null

    @JvmStatic
    fun getDohUrl(type: Int): String {
        var json: String = Hawk.get(HawkConfig.DOH_JSON, "")
        if (json.isEmpty()) json = dnsConfigJson
        val jsonArray = JsonParser.parseString(json).asJsonArray
        if (type in 1 until dnsHttpsList.size) {
            val dnsConfig = jsonArray.get(type - 1).asJsonObject
            return dnsConfig.get("url").asString // 获取对应的 URL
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
            val dnsConfig = jsonArray.get(i).asJsonObject
            val name = if (dnsConfig.has("name")) dnsConfig.get("name").asString else "Unknown Name"
            dnsHttpsList.add(name)
        }
        if (Hawk.get(HawkConfig.DOH_URL, 0) + 1 > dnsHttpsList.size) Hawk.put(HawkConfig.DOH_URL, 0)
        myHosts = ApiConfig.get().myHost
    }

    private fun DohIps(ips: JsonArray?): List<InetAddress> {
        val inetAddresses = ArrayList<InetAddress>()
        if (ips != null) {
            for (j in 0 until ips.size()) {
                try {
                    inetAddresses.add(InetAddress.getByName(ips.get(j).asString)) // 添加到 List 中
                } catch (e: Exception) {
                    e.printStackTrace() // 处理无效的 IP 字符串
                }
            }
        }
        return inetAddresses
    }

    private fun initDnsOverHttps() {
        var dohSelector: Int = Hawk.get(HawkConfig.DOH_URL, 0)
        var ips: JsonArray? = null
        try {
            dnsHttpsList.clear()
            dnsHttpsList.add("关闭")
            var json: String = Hawk.get(HawkConfig.DOH_JSON, "")
            if (json.isEmpty()) json = dnsConfigJson
            val jsonArray = JsonParser.parseString(json).asJsonArray
            if (dohSelector > jsonArray.size()) {
                Hawk.put(HawkConfig.DOH_URL, 0)
                dohSelector = 0
            }
            for (i in 0 until jsonArray.size()) {
                val dnsConfig = jsonArray.get(i).asJsonObject
                val name = if (dnsConfig.has("name")) dnsConfig.get("name").asString else "Unknown Name"
                dnsHttpsList.add(name)
                if (dohSelector == i + 1) ips = if (dnsConfig.has("ips")) dnsConfig.getAsJsonArray("ips") else null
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
        builder.cache(Cache(File(App.getInstance().cacheDir.absolutePath, "dohcache"), 100L * 1024 * 1024))
        val dohClient = builder.build()
        val dohUrl = getDohUrl(Hawk.get(HawkConfig.DOH_URL, 0))
        val bootstrap = if (ips != null && dohUrl != "https://doh.pub/dns-query") DohIps(ips) else null
        dnsOverHttps = DnsOverHttps.Builder().client(dohClient)
            .url(if (dohUrl.isEmpty()) null else HttpUrl.get(dohUrl))
            .bootstrapDnsHosts(bootstrap)
            .build()
    }

    // 自定义 DNS 解析器
    private class CustomDns : Dns {
        private var map: ConcurrentHashMap<String, List<InetAddress>>? = null
        private val excludeIps =
            "2409:8087:6c02:14:100::14,2409:8087:6c02:14:100::18,39.134.108.253,39.134.108.245"

        override fun lookup(hostname: String): List<InetAddress> {
            var host = hostname
            var hosts = myHosts
            if (hosts == null) hosts = ApiConfig.get().myHost
            if (hosts != null && hosts.isNotEmpty() && hosts.containsKey(host)) {
                host = hosts[host] ?: host
            }
            return if (isValidIpAddress(host)) {
                listOf(InetAddress.getByName(host))
            } else {
                val dns: Dns = dnsOverHttps ?: Dns.SYSTEM
                dns.lookup(host)
            }
        }

        @Synchronized
        fun mapHosts(hosts: Map<String, String>) {
            val newMap = ConcurrentHashMap<String, List<InetAddress>>()
            for ((key, value) in hosts) {
                if (isValidIpAddress(value)) {
                    newMap[key] = listOf(InetAddress.getByName(value))
                } else {
                    newMap[key] = getAllByName(value)
                }
            }
            map = newMap
        }

        private fun getAllByName(host: String): List<InetAddress> {
            return try {
                // 获取所有与主机名关联的 IP 地址
                val allAddresses = InetAddress.getAllByName(host)
                if (excludeIps.isEmpty()) return allAddresses.toList()
                // 创建一个列表用于存储有效的 IP 地址
                val validAddresses = ArrayList<InetAddress>()
                val excludeIpsSet = HashSet<String>()
                for (ip in excludeIps.split(",")) {
                    excludeIpsSet.add(ip.trim()) // 添加到集合，去除多余的空格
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

        //简单判断减少开销
        private fun isValidIpAddress(str: String): Boolean {
            if (str.indexOf('.') > 0) return isValidIPv4(str)
            return str.indexOf(':') > 0
        }

        private fun isValidIPv4(str: String): Boolean {
            val parts = str.split("\\.".toRegex())
            if (parts.size != 4) return false
            for (part in parts) {
                try {
                    part.toInt()
                } catch (e: NumberFormatException) {
                    return false
                }
            }
            return true
        }
    }

    private var defaultClientInstance: OkHttpClient? = null
    private var noRedirectClientInstance: OkHttpClient? = null

    @JvmStatic
    fun getDefaultClient(): OkHttpClient? {
        return defaultClientInstance
    }

    @JvmStatic
    fun getNoRedirectClient(): OkHttpClient? {
        return noRedirectClientInstance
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
        builder.addInterceptor(ProbeRequestRecorder.interceptor())

        builder.readTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
        builder.writeTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
        builder.connectTimeout(10_000L, TimeUnit.MILLISECONDS)
        builder.connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        builder.retryOnConnectionFailure(true)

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
        // 主页/分类/详情/图片并行请求较多，提高总并发与单域名并发上限，复用长连接
        okHttpClient.dispatcher().setMaxRequests(64)
        okHttpClient.dispatcher().setMaxRequestsPerHost(10)
        OkGo.getInstance().setOkHttpClient(okHttpClient)

        defaultClientInstance = okHttpClient

        builder.followRedirects(false)
        builder.followSslRedirects(false)
        noRedirectClientInstance = builder.build()

        initExoOkHttpClient()
        initPicasso(okHttpClient)
    }

    @JvmStatic
    @Synchronized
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
        builder.addInterceptor(ProbeRequestRecorder.interceptor())

        builder.readTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
        builder.writeTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
        builder.connectTimeout(10_000L, TimeUnit.MILLISECONDS)
        builder.connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        builder.retryOnConnectionFailure(true)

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
        okHttpClient.dispatcher().setMaxRequests(64)
        okHttpClient.dispatcher().setMaxRequestsPerHost(10)
        OkGo.getInstance().setOkHttpClient(okHttpClient)

        defaultClientInstance = okHttpClient

        builder.followRedirects(false)
        builder.followSslRedirects(false)
        noRedirectClientInstance = builder.build()

        initExoOkHttpClient()
        Parser.resetHttpClient()
        com.github.catvod.net.OkHttp.resetClient()
    }

    private fun initPicasso(client: OkHttpClient) {
        client.dispatcher().setMaxRequestsPerHost(10)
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
            // 自定义一个信任所有证书的TrustManager，添加SSLSocketFactory的时候要用到
            val trustAllCert = object : X509TrustManager {
                @Throws(CertificateException::class)
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                }

                @Throws(CertificateException::class)
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> {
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
