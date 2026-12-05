package com.blinkbox.tv.spider.server

import android.content.Context
import android.os.Environment
import android.util.Log

import com.blinkbox.tv.spider.JarProxyBridge
import com.blinkbox.tv.spider.js.AppLog
import com.github.catvod.Proxy
import com.github.catvod.crawler.JsLoader

import fi.iki.elonen.NanoHTTPD

import org.json.JSONArray
import org.json.JSONObject

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

/**
 * 与 AVBox RemoteServer 对齐的本地 HTTP 服务。
 *
 * 运行在 :spider 进程内 —— JS 源的 proxyLocal() 与 JAR 同进程，才能把
 * 脚本返回的 InputStream 直接写回播放器；主进程只需访问 127.0.0.1。
 *
 * 路由：
 *   /proxy?do=js        → JsLoader.proxyInvoke（JS 源 proxy/js2Proxy）
 *   /proxy?go=live      → StreamProxy.itv（m3u8/ts/key 带请求头转发）
 *   /proxy?go=bom       → StreamProxy.removeBOMFromM3U8
 *   /proxyM3u8?k=       → 内存中的净化后 m3u8
 *   /cache?do=get|set|del → JS 源缓存
 *   /file/...           → 外部存储文件
 */
class RemoteServer(
    port: Int,
    private val hostContext: Context,
    private val jsLoader: JsLoader,
) : NanoHTTPD(port) {

    @Volatile
    private var isStarted = false

    private val cachePrefs by lazy {
        hostContext.getSharedPreferences("spider_proxy_cache", Context.MODE_PRIVATE)
    }

    override fun start(timeout: Int, daemon: Boolean) {
        super.start(timeout, daemon)
        isStarted = true
    }

    override fun stop() {
        super.stop()
        isStarted = false
    }

    fun isStarting(): Boolean = isStarted

    fun serverAddress(): String = "http://" + getLocalIPAddress() + ":" + serverPort + "/"

    fun loadAddress(): String = "http://127.0.0.1:" + serverPort + "/"

    override fun serve(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val uri = session.uri
        if (uri.isNotEmpty()) {
            var fileName = uri.trim { it <= ' ' }
            if (fileName.indexOf('?') >= 0) fileName = fileName.substring(0, fileName.indexOf('?'))
            if (session.method == NanoHTTPD.Method.GET) {
                if (isProxyRequest(fileName, session.parms)) return handleProxy(session)
                if (fileName.startsWith("/cache")) return handleCache(session, null)
                if (fileName.startsWith("/proxyM3u8")) {
                    val content = getM3u8Content(session.parms?.get("k"))
                        ?: return createPlainTextResponse(
                            NanoHTTPD.Response.Status.NOT_FOUND,
                            "m3u8 slot not found",
                        )
                    return NanoHTTPD.newFixedLengthResponse(
                        NanoHTTPD.Response.Status.OK,
                        "application/vnd.apple.mpegurl",
                        content,
                    )
                }
                if (fileName.startsWith("/file/")) return handleFile(fileName)
            } else if (session.method == NanoHTTPD.Method.POST) {
                val files = HashMap<String, String>()
                try {
                    val contentType = session.headers["content-type"]
                    if (contentType != null && contentType.lowercase().contains("multipart/form-data")) {
                        // NanoHTTPD 2.3.1 需要 charset 才肯解析 boundary
                        if (!contentType.lowercase().contains("charset=")) {
                            session.headers["content-type"] = contentType.trimEnd(';') + "; charset=utf-8"
                        }
                    }
                    session.parseBody(files)
                } catch (e: IOException) {
                    return createPlainTextResponse(
                        NanoHTTPD.Response.Status.INTERNAL_ERROR,
                        "SERVER INTERNAL ERROR: IOException: " + e.message,
                    )
                } catch (e: NanoHTTPD.ResponseException) {
                    return createPlainTextResponse(e.status, e.message)
                }
                if (fileName.startsWith("/cache")) return handleCache(session, files)
            }
        }
        return createPlainTextResponse(NanoHTTPD.Response.Status.NOT_FOUND, "Not Found")
    }

    private fun isProxyRequest(fileName: String, params: Map<String, String>?): Boolean {
        if (fileName != "/proxy" && fileName != "/") return false
        // JAR 的代理地址可能只有 siteKey/url，没有 do；FongMi 对 /proxy 全量转发
        return params != null && params.isNotEmpty()
    }

    private fun handleProxy(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val params = HashMap<String, String>(session.headers)
        session.parms?.let { params.putAll(it) }

        // JAR 内的 com.github.catvod.spider.Proxy 优先：HxqAmns 等壳站靠它
        // 处理 do=ck（端口探测）和加密播放代理。do=js/py 仍交给脚本引擎。
        val jarFirst = params["do"] != "js" && params["do"] != "py" && !params.containsKey("go")
        if (jarFirst) {
            val jarProxy = JarProxyBridge.proxyInvoke(params)
            if (jarProxy != null) return getProxy(jarProxy, params["url"])
        }
        if (params["do"] == "ck") {
            return getProxy(
                arrayOf<Any?>(200, "text/plain; charset=utf-8", ByteArrayInputStream("ok".toByteArray())),
                params["url"],
            )
        }
        if (params.containsKey("do")) {
            return getProxy(jsLoader.proxyInvoke(params), params["url"])
        }
        if (params.containsKey("go")) {
            return getProxy(StreamProxy.proxy(params), params["url"])
        }
        // 只有 siteKey/url 的 JAR 代理，再给一次机会
        return getProxy(JarProxyBridge.proxyInvoke(params), params["url"])
    }

    private fun handleCache(
        session: NanoHTTPD.IHTTPSession,
        files: Map<String, String>?,
    ): NanoHTTPD.Response {
        val params = HashMap<String, String>()
        session.parms?.let { params.putAll(it) }
        files?.let { params.putAll(it) }
        val key = params["key"]
        if (key.isNullOrEmpty()) {
            return createPlainTextResponse(NanoHTTPD.Response.Status.OK, "")
        }
        val cacheKey = "cache_" + (params["rule"]?.takeIf { it.isNotEmpty() }?.plus("_") ?: "") + key
        when (params["do"]) {
            "get" -> return createPlainTextResponse(
                NanoHTTPD.Response.Status.OK,
                cachePrefs.getString(cacheKey, "").orEmpty(),
            )

            "set" -> cachePrefs.edit().putString(cacheKey, params["value"].orEmpty()).apply()
            "del" -> cachePrefs.edit().remove(cacheKey).apply()
        }
        return createPlainTextResponse(NanoHTTPD.Response.Status.OK, "OK")
    }

    private fun handleFile(fileName: String): NanoHTTPD.Response {
        return try {
            val relative = fileName.substring(6)
            if (relative.contains("..")) {
                return createPlainTextResponse(NanoHTTPD.Response.Status.FORBIDDEN, "Forbidden")
            }
            val root = Environment.getExternalStorageDirectory().absolutePath
            val localFile = File("$root/$relative")
            when {
                localFile.isDirectory -> NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK,
                    NanoHTTPD.MIME_PLAINTEXT,
                    fileList(root, relative),
                )

                localFile.isFile -> NanoHTTPD.newChunkedResponse(
                    NanoHTTPD.Response.Status.OK,
                    "application/octet-stream",
                    FileInputStream(localFile),
                )

                else -> createPlainTextResponse(
                    NanoHTTPD.Response.Status.INTERNAL_ERROR,
                    "File ${localFile.absolutePath} not found!",
                )
            }
        } catch (th: Throwable) {
            createPlainTextResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, th.message)
        }
    }

    private fun fileTime(time: Long, fmt: String): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = time
        return SimpleDateFormat(fmt).format(calendar.time)
    }

    private fun fileList(root: String, path: String): String {
        val file = File("$root/$path")
        val list = file.listFiles()
        val info = JSONObject()
        info.put("remote", serverAddress().replace("http://", "clan://"))
        info.put("del", 0)
        info.put("parent", if (path.isEmpty()) "." else file.parentFile?.absolutePath.orEmpty().replace("$root/", "").replace(root, ""))
        if (list == null) {
            info.put("files", JSONArray())
            return info.toString()
        }
        list.sortWith { o1, o2 ->
            when {
                o1.isDirectory && o2.isFile -> -1
                o1.isFile && o2.isDirectory -> 1
                else -> o1.name.compareTo(o2.name)
            }
        }
        val result = JSONArray()
        for (f in list) {
            if (f.name.startsWith(".")) {
                if (f.name == ".tvbox_folder") info.put("del", 1)
                continue
            }
            result.put(
                JSONObject().apply {
                    put("name", f.name)
                    put("path", f.absolutePath.replace("$root/", ""))
                    put("time", fileTime(f.lastModified(), "yyyy/MM/dd aHH:mm:ss"))
                    put("dir", if (f.isDirectory) 1 else 0)
                },
            )
        }
        info.put("files", result)
        return info.toString()
    }

    private fun getProxy(rs: Array<Any?>?, url: String?): NanoHTTPD.Response {
        try {
            if (rs == null || rs.size < 3) {
                AppLog.e("echo-proxy error: empty proxy result")
                return createPlainTextResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, "500")
            }
            if (rs[0] is NanoHTTPD.Response) return rs[0] as NanoHTTPD.Response
            val code = (rs[0] as? Number)?.toInt() ?: 0
            val mime = (rs[1] as? String)?.takeIf { it.isNotEmpty() } ?: "application/octet-stream"
            val body = rs[2] as? InputStream
            val probe = body?.let { PushbackInputStream(it, 1) }
            val firstByte = try {
                probe?.read() ?: -1
            } catch (th: Throwable) {
                -1
            }
            val m3u8 = ProxyResponsePolicy.isM3u8Mime(mime)
            val status = ProxyResponsePolicy.effectiveStatus(code, mime, firstByte)
            if (status != code) {
                AppLog.e("echo-proxy-m3u8 empty body code=$code url=" + url.orEmpty().takeLast(80))
                return createPlainTextResponse(nanoStatus(status), "empty m3u8")
            }
            if (probe == null) {
                return NanoHTTPD.newFixedLengthResponse(nanoStatus(status), mime, "")
            }
            if (firstByte >= 0) probe.unread(firstByte)
            val stream = if (m3u8) ProxyBodyStream(probe, url) else probe
            val response = NanoHTTPD.newChunkedResponse(nanoStatus(status), mime, stream)
            if (rs.size >= 4 && rs[3] is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                val headers = rs[3] as Map<String, String>
                for (key in headers.keys) {
                    response.addHeader(key, headers[key])
                }
            }
            return response
        } catch (th: Throwable) {
            AppLog.e("echo-proxy error: " + th.message)
            return createPlainTextResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, "500")
        }
    }

    private fun nanoStatus(code: Int): NanoHTTPD.Response.IStatus =
        NanoHTTPD.Response.Status.lookup(code) ?: NanoHTTPD.Response.Status.INTERNAL_ERROR

    private class ProxyBodyStream(
        private val delegate: InputStream,
        private val url: String?,
    ) : InputStream() {

        private var count = 0

        private var closed = false

        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) count += 1
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = delegate.read(b, off, len)
            if (read > 0) count += read
            return read
        }

        override fun available(): Int = delegate.available()

        override fun close() {
            synchronized(this) {
                if (closed) return
                closed = true
            }
            try {
                delegate.close()
            } finally {
                AppLog.i("echo-proxy-m3u8 served bytes=$count url=" + url.orEmpty().takeLast(80))
            }
        }
    }

    companion object {

        @JvmField
        var serverPort: Int = Proxy.DEFAULT_PORT

        private const val M3U8_SLOT_LIMIT = 4

        private val m3u8Seq = AtomicLong(0)

        private val m3u8Slots: MutableMap<String, String> = Collections.synchronizedMap(
            object : LinkedHashMap<String, String>(8, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, String>,
                ): Boolean = size > M3U8_SLOT_LIMIT
            },
        )

        @JvmStatic
        fun putM3u8Content(content: String): String {
            val key = "${System.currentTimeMillis()}-${m3u8Seq.incrementAndGet()}"
            m3u8Slots[key] = content
            return key
        }

        @JvmStatic
        fun getM3u8Content(key: String?): String? = if (key == null) null else m3u8Slots[key]

        @JvmStatic
        fun createPlainTextResponse(status: NanoHTTPD.Response.IStatus, text: String?): NanoHTTPD.Response =
            NanoHTTPD.newFixedLengthResponse(status, NanoHTTPD.MIME_PLAINTEXT, text)

        @JvmStatic
        fun getLocalIPAddress(): String {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val networkInterface = interfaces.nextElement()
                    val name = networkInterface.displayName
                    if (name != "eth0" && name != "wlan0") continue
                    val addresses = networkInterface.inetAddresses
                    while (addresses.hasMoreElements()) {
                        val address = addresses.nextElement()
                        if (!address.isLoopbackAddress && address is Inet4Address) {
                            val host = address.hostAddress
                            if (!host.isNullOrEmpty()) return host
                        }
                    }
                }
                "0.0.0.0"
            } catch (th: Throwable) {
                Log.w("BlinkProxy", "读取本机 IP 失败：${th.message}")
                "0.0.0.0"
            }
        }
    }
}
