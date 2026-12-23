package com.github.tvbox.osc.server

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Base64
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.event.ServerEvent
import com.github.tvbox.osc.receiver.PushReceiver
import com.github.tvbox.osc.ui.activity.DetailActivity
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.Proxy
import com.github.tvbox.osc.util.RegexUtils
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import fi.iki.elonen.NanoHTTPD
import org.greenrobot.eventbus.EventBus
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Calendar
import java.util.Enumeration
import java.util.HashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * @author pj567
 * @date :2021/1/5
 * @description:
 */
open class RemoteServer(port: Int, context: Context) : NanoHTTPD(port) {
    private val mContext: Context = context
    private var isStarted = false
    var dataReceiver: DataReceiver? = null
    private val getRequestList = ArrayList<RequestProcess>()
    private val postRequestList = ArrayList<RequestProcess>()

    init {
        addGetRequestProcess()
        addPostRequestProcess()
    }

    private fun addGetRequestProcess() {
        getRequestList.add(RawRequestProcess(mContext, "/", R.raw.index, NanoHTTPD.MIME_HTML))
        getRequestList.add(RawRequestProcess(mContext, "/index.html", R.raw.index, NanoHTTPD.MIME_HTML))
        getRequestList.add(RawRequestProcess(mContext, "/style.css", R.raw.style, "text/css"))
        getRequestList.add(RawRequestProcess(mContext, "/ui.css", R.raw.ui, "text/css"))
        getRequestList.add(RawRequestProcess(mContext, "/jquery.js", R.raw.jquery, "application/x-javascript"))
        getRequestList.add(RawRequestProcess(mContext, "/script.js", R.raw.script, "application/x-javascript"))
        getRequestList.add(RawRequestProcess(mContext, "/transfer.html", R.raw.transfer, NanoHTTPD.MIME_HTML))
        getRequestList.add(RawRequestProcess(mContext, "/favicon.ico", R.drawable.app_icon, "image/x-icon"))
        getRequestList.add(CacheRequestProcess())
    }

    private fun addPostRequestProcess() {
        postRequestList.add(InputRequestProcess(this))
        postRequestList.add(CacheRequestProcess())
    }

    @Throws(IOException::class)
    override fun start(timeout: Int, daemon: Boolean) {
        isStarted = true
        super.start(timeout, daemon)
        EventBus.getDefault().post(ServerEvent(ServerEvent.SERVER_SUCCESS))
    }

    override fun stop() {
        super.stop()
        isStarted = false
    }

    private fun getProxy(rs: Array<Any?>?): NanoHTTPD.Response {
        try {
            if (rs == null || rs.size < 3) {
                LOG.e("echo-proxy error: empty proxy result")
                return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, NanoHTTPD.MIME_PLAINTEXT, "500")
            }
            if (rs[0] is NanoHTTPD.Response) return rs[0] as NanoHTTPD.Response
            val code = rs[0] as Int
            val mime: String? = if (rs[1] != null) rs[1] as String else null
            val stream: InputStream? = if (rs[2] != null) rs[2] as InputStream else null
            val response = NanoHTTPD.newChunkedResponse(
                NanoHTTPD.Response.Status.lookup(code),
                mime,
                stream
            )
            // 添加头部信息
            if (rs.size >= 4 && rs[3] is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                val mapHeader = rs[3] as Map<String, String>
                if (mapHeader.isNotEmpty()) {
                    for (key in mapHeader.keys) {
                        response.addHeader(key, mapHeader[key])
                    }
                }
            }
            return response
        } catch (th: Throwable) {
            LOG.e("echo-proxy error: " + th.message)
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, NanoHTTPD.MIME_PLAINTEXT, "500")
        }
    }

    override fun serve(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        EventBus.getDefault().post(ServerEvent(ServerEvent.SERVER_CONNECTION))
        if (session.uri.isNotEmpty()) {
            var fileName = session.uri.trim()
            if (fileName.indexOf('?') >= 0) {
                fileName = fileName.substring(0, fileName.indexOf('?'))
            }
            if (session.method == NanoHTTPD.Method.GET) {
                if (isProxyRequest(fileName, session.parms)) {
                    return handleProxy(session)
                }
                for (process in getRequestList) {
                    if (process.isRequest(session, fileName)) {
                        return process.doResponse(session, fileName, session.parms, emptyMap())
                    }
                }
                if (fileName == "/transfer/files") {
                    return transferFiles()
                }
                if (fileName == "/transfer/progress") {
                    val progress = JsonObject()
                    progress.addProperty("name", transferProgressName)
                    progress.addProperty("progress", transferProgress)
                    return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "application/json; charset=utf-8", progress.toString())
                }
                if (fileName.startsWith("/file/")) {
                    try {
                        val f = fileName.substring(6)
                        val root = Environment.getExternalStorageDirectory().absolutePath
                        val file = "$root/$f"
                        val localFile = File(file)
                        if (localFile.exists()) {
                            if (localFile.isFile) {
                                return NanoHTTPD.newChunkedResponse(NanoHTTPD.Response.Status.OK, "application/octet-stream", FileInputStream(localFile))
                            } else {
                                return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, fileList(root, f))
                            }
                        } else {
                            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, NanoHTTPD.MIME_PLAINTEXT, "File $file not found!")
                        }
                    } catch (th: Throwable) {
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, NanoHTTPD.MIME_PLAINTEXT, th.message)
                    }
                } else if (fileName == "/dns-query") {
                    val name = session.parms["name"]
                    var rs = ByteArray(0)
                    try {
                        rs = OkGoHelper.dnsOverHttps!!.lookupHttpsForwardSync(name)
                    } catch (th: Throwable) {
                        rs = ByteArray(0)
                    }
                    return NanoHTTPD.newFixedLengthResponse(
                        NanoHTTPD.Response.Status.OK,
                        "application/dns-message",
                        ByteArrayInputStream(rs),
                        rs.size.toLong()
                    )
                } else if (fileName.startsWith("/push/")) {
                    var url = fileName.substring(6)
                    if (url.startsWith("b64:")) {
                        url = String(
                            Base64.decode(url.substring(4), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP),
                            Charsets.UTF_8
                        )
                    } else {
                        url = URLDecoder.decode(url)
                    }
                    PushReceiver.send(mContext, url)
                    return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "ok")
                } else if (fileName == "/action") {
                    return handleAction(session.parms)
                } else if (fileName == "/media") {
                    return handleMedia()
                } else if (fileName.startsWith("/proxyM3u8")) {
//                    LOG.i("echo-proxyM3u8 length:" + (m3u8Content == null ? 0 : m3u8Content.length()))
                    return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "application/vnd.apple.mpegurl", m3u8Content ?: "")
                } else if (fileName.startsWith("/dash/")) {
                    val dashData = App.getInstance().getDashData()
                    try {
                        val data = String(
                            Base64.decode(dashData!!, Base64.DEFAULT or Base64.NO_WRAP),
                            Charsets.UTF_8
                        )
                        return NanoHTTPD.newFixedLengthResponse(
                            NanoHTTPD.Response.Status.OK,
                            "application/dash+xml",
                            data
                        )
                    } catch (th: Throwable) {
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, NanoHTTPD.MIME_PLAINTEXT, dashData)
                    }
                }
            } else if (session.method == NanoHTTPD.Method.POST) {
                val files = HashMap<String, String>()
                try {
                    if (session.headers.containsKey("content-type")) {
                        val hd = session.headers["content-type"]
                        if (hd != null) {
                            // cuke: 修正中文乱码问题
                            val lower = hd.lowercase()
                            if (lower.contains("multipart/form-data") && !lower.contains("charset=")) {
                                val matcher = RegexUtils.getPattern("[ |\t]*(boundary[ |\t]*=[ |\t]*['|\"]?[^\"^'^;^,]*['|\"]?)", Pattern.CASE_INSENSITIVE).matcher(hd)
                                val boundary: String? = if (matcher.find()) matcher.group(1) else null
                                if (boundary != null) {
                                    session.headers["content-type"] = "multipart/form-data; charset=utf-8; $boundary"
                                }
                            }
                        }
                    }
                    session.parseBody(files)
                } catch (IOExc: IOException) {
                    return createPlainTextResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, "SERVER INTERNAL ERROR: IOException: " + IOExc.message)
                } catch (rex: NanoHTTPD.ResponseException) {
                    return createPlainTextResponse(rex.status, rex.message)
                }
                for (process in postRequestList) {
                    if (process.isRequest(session, fileName)) {
                        return process.doResponse(session, fileName, session.parms, files)
                    }
                }
                try {
                    val params = session.parms
                    if (fileName == "/transfer/progress") {
                        transferProgressName = safeTransferName(params["name"])
                        try {
                            transferProgress = Math.max(0, Math.min(100, Integer.parseInt(params["progress"])))
                        } catch (ignored: Throwable) {
                            transferProgress = 0
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/transfer/upload") {
                        val name = safeTransferName(params["name"])
                        for (k in files.keys) {
                            if ("file" == k || k.startsWith("files-")) {
                                val tmp = File(files[k]!!)
                                if (name.isNotEmpty() && tmp.exists()) {
                                    synchronized(RemoteServer::class.java) {
                                        val target = uniqueTransferFile(name)
                                        target.createNewFile()
                                        FileUtils.copyFile(tmp, target)
                                    }
                                    transferProgress = 100
                                }
                                if (tmp.exists()) tmp.delete()
                            }
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/transfer/delete") {
                        val name = safeTransferName(params["name"])
                        if (name.isNotEmpty()) {
                            val target = File(getTransferDirectory(), name)
                            if (target.exists() && target.isFile) target.delete()
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/upload") {
                        val path = params["path"]
                        for (k in files.keys) {
                            if (k.startsWith("files-")) {
                                val fn = params[k]
                                val tmp = File(files[k]!!)
                                val root = Environment.getExternalStorageDirectory().absolutePath
                                val file = File("$root/$path/$fn")
                                if (file.exists()) file.delete()
                                if (tmp.exists()) {
                                    if (fn!!.lowercase().endsWith(".zip")) {
                                        unzip(tmp, "$root/$path")
                                    } else {
                                        FileUtils.copyFile(tmp, file)
                                    }
                                }
                                if (tmp.exists()) tmp.delete()
                            }
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/newFolder") {
                        val path = params["path"]
                        val name = params["name"]
                        val root = Environment.getExternalStorageDirectory().absolutePath
                        val file = File("$root/$path/$name")
                        if (!file.exists()) {
                            file.mkdirs()
                            val flag = File("$root/$path/$name/.tvbox_folder")
                            if (!flag.exists()) flag.createNewFile()
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/delFolder") {
                        val path = params["path"]
                        val root = Environment.getExternalStorageDirectory().absolutePath
                        val file = File("$root/$path")
                        if (file.exists()) {
                            FileUtils.recursiveDelete(file)
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    } else if (fileName == "/delFile") {
                        val path = params["path"]
                        val root = Environment.getExternalStorageDirectory().absolutePath
                        val file = File("$root/$path")
                        if (file.exists()) {
                            file.delete()
                        }
                        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                    }
                } catch (th: Throwable) {
                    return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "OK")
                }
            }
        }
        //default page: index.html
        return getRequestList[0].doResponse(session, "", emptyMap(), emptyMap())
    }

    private fun transferFiles(): NanoHTTPD.Response {
        val array = JsonArray()
        val files = getTransferDirectory().listFiles()
        if (files != null) {
            Arrays.sort(files) { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
            for (file in files) {
                if (!file.isFile) continue
                val item = JsonObject()
                item.addProperty("name", file.name)
                item.addProperty("size", file.length())
                item.addProperty("modified", file.lastModified())
                array.add(item)
            }
        }
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "application/json; charset=utf-8", array.toString())
    }

    private fun isProxyRequest(fileName: String, params: Map<String, String>?): Boolean {
        if (params == null) return false
        if (!params.containsKey("do") && !params.containsKey("go")) return false
        return fileName == "/proxy" || fileName == "/"
    }

    private fun handleProxy(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val params: MutableMap<String, String> = HashMap<String, String>(session.parms)
        params.putAll(session.headers)
        if (params.containsKey("do")) {
            val isDanmuProxy = "danmu" == params["do"]
            if (isDanmuProxy) normalizeDanmuParams(params)
            if (isDanmuProxy) LOG.i("echo-proxy-danmu params: " + params.toString())
            val rs = ApiConfig.get().proxyLocal(params)
            return getProxy(rs)
        }
        if (params.containsKey("go")) {
            val rs = Proxy.proxy(params)
            return getProxy(rs)
        }
        return getProxy(null)
    }

    private fun handleAction(params: Map<String, String>?): NanoHTTPD.Response {
        if (params == null) return createPlainTextResponse(NanoHTTPD.Response.Status.OK, "ok")
        val action = params["do"]
        if ("refresh" == action) {
            handleRefreshAction(params)
        }
        return createPlainTextResponse(NanoHTTPD.Response.Status.OK, "ok")
    }

    private fun handleRefreshAction(params: Map<String, String>) {
        val type = params["type"]
        if ("danmaku" == type) {
            val path = params["path"]
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_DANMU_REFRESH, path ?: ""))
        }
    }

    private fun handleMedia(): NanoHTTPD.Response {
        try {
            val activity = App.getInstance().getCurrentActivity()
            if (activity == null) return createJSONResponse(NanoHTTPD.Response.Status.OK, "{}")
            val latch = CountDownLatch(1)
            val result = arrayOf(JsonObject())
            val act: Activity = activity
            Handler(Looper.getMainLooper()).post {
                try {
                    if (act is DetailActivity) {
                        val playFragment: PlayFragment? = act.getPlayFragment()
                        if (playFragment != null) result[0] = playFragment.getMediaInfo()
                    }
                } catch (th: Throwable) {
                    LOG.e("echo-media handleMedia error: " + th.message)
                } finally {
                    latch.countDown()
                }
            }
            latch.await(2, TimeUnit.SECONDS)
            return createJSONResponse(NanoHTTPD.Response.Status.OK, result[0].toString())
        } catch (th: Throwable) {
            LOG.e("echo-media error: " + th.message)
            return createJSONResponse(NanoHTTPD.Response.Status.OK, "{}")
        }
    }

    private fun normalizeDanmuParams(params: MutableMap<String, String>) {
        try {
            val vodInfo = App.getInstance().getVodInfo() ?: return
            val vodName = vodInfo.name
            if (!TextUtils.isEmpty(vodName)) params["vodName"] = vodName!!
            if (!isNumeric(params["vodIndex"])) {
                val episode = getCurrentEpisodeIndex(vodInfo)
                if (!TextUtils.isEmpty(episode)) params["vodIndex"] = episode
            }
        } catch (th: Throwable) {
            LOG.e("echo-proxy-danmu normalize error: " + th.message)
        }
    }

    private fun getCurrentEpisodeIndex(vodInfo: VodInfo): String {
        if (vodInfo.seriesMap != null && !TextUtils.isEmpty(vodInfo.playFlag)) {
            val series = vodInfo.seriesMap!![vodInfo.playFlag]
            if (series != null && vodInfo.playIndex >= 0 && vodInfo.playIndex < series.size) {
                val current = series[vodInfo.playIndex]
                if (current != null && !TextUtils.isEmpty(current.name)) {
                    val number = extractNumber(current.name)
                    return if (TextUtils.isEmpty(number)) current.name!! else number
                }
            }
        }
        return (Math.max(0, vodInfo.playIndex) + 1).toString()
    }

    private fun isNumeric(text: String?): Boolean {
        return !TextUtils.isEmpty(text) && text!!.matches(Regex("\\d+"))
    }

    private fun extractNumber(text: String?): String {
        if (TextUtils.isEmpty(text)) return ""
        val matcher = RegexUtils.getPattern("\\d+").matcher(text)
        return if (matcher.find()) matcher.group() else ""
    }

    fun isStarting(): Boolean {
        return isStarted
    }

    val serverAddress: String
        get() {
            val ipAddress = getLocalIPAddress(mContext)
            return "http://$ipAddress:$serverPort/"
        }

    val loadAddress: String
        get() = "http://127.0.0.1:$serverPort/"

    fun fileTime(time: Long, fmt: String): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = time
        val date = calendar.time
        val sdf = SimpleDateFormat(fmt)
        return sdf.format(date)
    }

    fun fileList(root: String, path: String): String {
        val file = File("$root/$path")
        val list = file.listFiles()
        val info = JsonObject()
        info.addProperty("remote", serverAddress.replace("http://", "clan://"))
        info.addProperty("del", 0)
        if (path.isEmpty()) {
            info.addProperty("parent", ".")
        } else {
            info.addProperty("parent", file.parentFile.absolutePath.replace("$root/", "").replace(root, ""))
        }
        if (list == null || list.isEmpty()) {
            info.add("files", JsonArray())
            return info.toString()
        }
        Arrays.sort(list) { o1, o2 ->
            if (o1.isDirectory && o2.isFile) {
                -1
            } else if (o1.isFile && o2.isDirectory) {
                1
            } else {
                o1.name.compareTo(o2.name)
            }
        }
        val result = JsonArray()
        for (f in list) {
            if (f.name.startsWith(".")) {
                if (f.name == ".tvbox_folder") {
                    info.addProperty("del", 1)
                }
                continue
            }
            val fileObj = JsonObject()
            fileObj.addProperty("name", f.name)
            fileObj.addProperty("path", f.absolutePath.replace("$root/", ""))
            fileObj.addProperty("time", fileTime(f.lastModified(), "yyyy/MM/dd aHH:mm:ss"))
            fileObj.addProperty("dir", if (f.isDirectory) 1 else 0)
            result.add(fileObj)
        }
        info.add("files", result)
        return info.toString()
    }

    @Throws(Throwable::class)
    fun unzip(zipFilePath: File, destDirectory: String) {
        val destDir = File(destDirectory)
        if (!destDir.exists()) {
            destDir.mkdirs()
        }
        val zip = ZipFile(zipFilePath)
        @Suppress("UNCHECKED_CAST")
        val iter = zip.entries() as Enumeration<ZipEntry>
        while (iter.hasMoreElements()) {
            val entry = iter.nextElement()
            val inputStream = zip.getInputStream(entry)
            val filePath = destDirectory + File.separator + entry.name
            if (!entry.isDirectory) {
                extractFile(inputStream, filePath)
            } else {
                val dir = File(filePath)
                if (!dir.exists()) dir.mkdirs()
                val flag = File("$dir/.tvbox_folder")
                if (!flag.exists()) flag.createNewFile()
            }
        }
    }

    @Throws(Throwable::class)
    fun extractFile(inputStream: InputStream, destFilePath: String) {
        val dst = File(destFilePath)
        if (dst.exists()) dst.delete()
        val bos = BufferedOutputStream(FileOutputStream(destFilePath))
        val bytesIn = ByteArray(2048)
        var len = inputStream.read(bytesIn)
        while (len > 0) {
            bos.write(bytesIn, 0, len)
            len = inputStream.read(bytesIn)
        }
        bos.close()
    }

    companion object {
        @JvmField
        var serverPort: Int = 9978

        @JvmField
        var m3u8Content: String? = null

        @Volatile
        private var transferProgress: Int = 0

        @Volatile
        private var transferProgressName: String = ""

        @JvmStatic
        fun getTransferDirectory(): File {
            val dir = File(Environment.getExternalStorageDirectory(), "TVBox/Transfer")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

        private fun safeTransferName(value: String?): String {
            if (value == null) return ""
            var name = value.replace('\\', '/')
            val slash = name.lastIndexOf('/')
            if (slash >= 0) name = name.substring(slash + 1)
            name = name.trim()
            if (name.isEmpty() || "." == name || ".." == name) return ""
            return name.replace(Regex("[^a-zA-Z0-9._\\-一-龥() ]"), "_")
        }

        @Synchronized
        private fun uniqueTransferFile(name: String): File {
            val directory = getTransferDirectory()
            var target = File(directory, name)
            if (!target.exists()) return target
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val extension = if (dot > 0) name.substring(dot) else ""
            var index = 1
            do {
                target = File(directory, "$base ($index)$extension")
                index++
            } while (target.exists())
            return target
        }

        @JvmStatic
        fun createPlainTextResponse(status: NanoHTTPD.Response.IStatus, text: String?): NanoHTTPD.Response {
            return NanoHTTPD.newFixedLengthResponse(status, NanoHTTPD.MIME_PLAINTEXT, text)
        }

        @JvmStatic
        fun createJSONResponse(status: NanoHTTPD.Response.IStatus, text: String?): NanoHTTPD.Response {
            return NanoHTTPD.newFixedLengthResponse(status, "application/json", text)
        }

        fun newFixedLengthResponse(status: NanoHTTPD.Response.IStatus, mimeType: String?, data: InputStream?, totalBytes: Long): NanoHTTPD.Response {
            return NanoHTTPD.newFixedLengthResponse(status, mimeType, data, totalBytes)
        }

        @SuppressLint("DefaultLocale")
        @JvmStatic
        fun getLocalIPAddress(context: Context): String {
            val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ipAddress = wifiManager.connectionInfo.ipAddress
            if (ipAddress == 0) {
                try {
                    val enumerationNi = NetworkInterface.getNetworkInterfaces()
                    while (enumerationNi.hasMoreElements()) {
                        val networkInterface = enumerationNi.nextElement()
                        val interfaceName = networkInterface.displayName
                        if (interfaceName == "eth0" || interfaceName == "wlan0") {
                            val enumIpAddr = networkInterface.inetAddresses
                            while (enumIpAddr.hasMoreElements()) {
                                val inetAddress = enumIpAddr.nextElement()
                                if (!inetAddress.isLoopbackAddress && inetAddress is Inet4Address) {
                                    return inetAddress.hostAddress ?: "0.0.0.0"
                                }
                            }
                        }
                    }
                } catch (e: SocketException) {
                    e.printStackTrace()
                }
            } else {
                return String.format(
                    "%d.%d.%d.%d",
                    ipAddress and 0xff,
                    (ipAddress shr 8) and 0xff,
                    (ipAddress shr 16) and 0xff,
                    (ipAddress shr 24) and 0xff
                )
            }
            return "0.0.0.0"
        }
    }
}
