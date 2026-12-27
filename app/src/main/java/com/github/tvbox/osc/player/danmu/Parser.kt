package com.github.tvbox.osc.player.danmu

import android.graphics.Color
import android.text.TextUtils
import android.util.LruCache
import com.github.tvbox.osc.bean.Danmu
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.SSL.SSLSocketFactoryCompat
import master.flame.danmaku.danmaku.model.AlphaValue
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.Duration
import master.flame.danmaku.danmaku.model.IDanmakus
import master.flame.danmaku.danmaku.model.IDisplayer
import master.flame.danmaku.danmaku.model.SpecialDanmaku
import master.flame.danmaku.danmaku.model.android.DanmakuFactory
import master.flame.danmaku.danmaku.model.android.Danmakus
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.danmaku.util.DanmakuUtils
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSession
import javax.net.ssl.X509TrustManager

open class Parser @JvmOverloads constructor(
    input: String?,
    private val cancelChecker: CancelChecker? = null,
    initialPosition: Long = 0L
) : BaseDanmakuParser() {

    fun interface CancelChecker {
        fun isCancelled(): Boolean
    }

    private val initialPosition: Long = Math.max(0L, initialPosition)
    private val danmu: Danmu = Danmu.fromXml(
        resolveContent(input),
        this.initialPosition,
        cancelChecker?.let { checker -> Danmu.CancelChecker { checker.isCancelled() } }
    )
    private var scaleX = 0f
    private var scaleY = 0f
    private var index = 0
    private var beforeCursor = 0
    private var afterCursor = 0
    private var initialComplete = false

    open fun getDanmuCount(): Int {
        return danmu.data.size
    }

    private fun resolveContent(input: String?): String {
        if (isCancelled()) return ""
        if (TextUtils.isEmpty(input)) return ""
        val source = input!!.trim()
        if (source.startsWith("file")) return FileUtils.read(source)
        if (source.startsWith("http")) {
            // 同一地址（同一集）拖动进度、重开弹幕时直接复用已下载内容，避免反复请求
            val cached = readCache(source)
            if (cached != null) {
                LOG.i("echo-danmu cache hit, length: " + cached.length)
                return cached
            }
            val content = downloadHttp(source)
            if (content.isNotEmpty()) saveCache(source, content)
            return content
        }
        return source
    }

    private fun downloadHttp(source: String): String {
        try {
            if (isCancelled()) return ""
            val response = executeHttp(source)
            if (isCancelled()) {
                response.close()
                return ""
            }
            val content = readBody(response)
            LOG.i(
                "echo-danmu http code: " + response.code()
                    + ", encoding: " + response.header("Content-Encoding", "")
                    + ", length: " + content.length
            )
            return content
        } catch (e: SocketTimeoutException) {
            if (isLocalProxy(source)) {
                try {
                    LOG.e("echo-danmu load timeout, retry local proxy")
                    if (isCancelled()) return ""
                    val response = executeHttp(source)
                    if (isCancelled()) {
                        response.close()
                        return ""
                    }
                    val content = readBody(response)
                    LOG.i(
                        "echo-danmu retry http code: " + response.code()
                            + ", encoding: " + response.header("Content-Encoding", "")
                            + ", length: " + content.length
                    )
                    return content
                } catch (retryError: Throwable) {
                    LOG.e("echo-danmu retry error: " + retryError.message)
                }
            }
            LOG.e("echo-danmu load error: timeout")
            return ""
        } catch (th: Throwable) {
            if (source.startsWith("https") && isSslError(th)) {
                try {
                    LOG.i("echo-danmu ssl verify failed, retry unsafe ssl")
                    if (isCancelled()) return ""
                    val response = executeUnsafeHttp(source)
                    if (isCancelled()) {
                        response.close()
                        return ""
                    }
                    val content = readBody(response)
                    LOG.i(
                        "echo-danmu unsafe ssl http code: " + response.code()
                            + ", encoding: " + response.header("Content-Encoding", "")
                            + ", length: " + content.length
                    )
                    return content
                } catch (retryError: Throwable) {
                    LOG.e("echo-danmu unsafe ssl retry error: " + retryError.message)
                }
            }
            LOG.e("echo-danmu load error: " + th.message)
            return ""
        }
    }

    private fun isCancelled(): Boolean {
        return cancelChecker?.isCancelled() == true
    }

    private fun executeHttp(source: String): okhttp3.Response {
        val request = Request.Builder().url(source).get().build()
        return HTTP_CLIENT.newCall(request).execute()
    }

    private fun executeUnsafeHttp(source: String): okhttp3.Response {
        val request = Request.Builder().url(source).get().build()
        return UNSAFE_HTTP_CLIENT.newCall(request).execute()
    }

    private fun isSslError(th: Throwable?): Boolean {
        var current = th
        while (current != null) {
            if (current is SSLException) return true
            current = current.cause
        }
        return false
    }

    private fun isLocalProxy(source: String): Boolean {
        return source.startsWith("http://127.0.0.1:")
            || source.startsWith("http://localhost:")
    }

    protected override fun parse(): Danmakus {
        val data = danmu.data
        val start = 0
        val end = Math.min(data.size, start + INITIAL_BATCH_SIZE)
        beforeCursor = start
        afterCursor = end
        val items = createDanmakus(data, start, end)
        initialComplete = !isCancelled()
        LOG.i("echo-danmu rendered initial count: " + items.size + ", pending: " + (data.size - (end - start)))
        val result = Danmakus(IDanmakus.ST_BY_TIME)
        for (item in items) result.addItem(item)
        return result
    }

    @Synchronized
    open fun hasMoreDanmaku(): Boolean {
        return !initialComplete || beforeCursor > 0 || afterCursor < danmu.data.size
    }

    @Synchronized
    open fun parseNextBatch(): List<BaseDanmaku> {
        val data = danmu.data
        val from: Int
        val to: Int
        if (afterCursor < data.size) {
            from = afterCursor
            to = Math.min(data.size, from + APPEND_BATCH_SIZE)
            afterCursor = to
        } else if (beforeCursor > 0) {
            to = beforeCursor
            from = Math.max(0, to - APPEND_BATCH_SIZE)
            beforeCursor = from
        } else {
            return emptyList()
        }
        return createDanmakus(data, from, to)
    }

    private fun createDanmakus(data: List<Danmu.Data>, from: Int, to: Int): List<BaseDanmaku> {
        val items = ArrayList<BaseDanmaku>(to - from)
        for (i in from until to) {
            if (isCancelled()) break
            val danmaku = createDanmaku(data[i])
            if (danmaku != null) items.add(danmaku)
        }
        return items
    }

    override fun setDisplayer(display: IDisplayer): BaseDanmakuParser {
        super.setDisplayer(display)
        scaleX = mDispWidth / DanmakuFactory.BILI_PLAYER_WIDTH
        scaleY = mDispHeight / DanmakuFactory.BILI_PLAYER_HEIGHT
        return this
    }

    private fun createDanmaku(data: Danmu.Data): BaseDanmaku? {
        try {
            val values = data.param.split(",", limit = 5)
            if (values.size < 4) return null
            val type = values[1].toInt()
            val item = mContext.mDanmakuFactory.createDanmaku(type, mContext) ?: return null
            val time = (values[0].toFloat() * 1000).toLong()
            val size = values[2].toFloat() * Math.max(1.0f, mDispDensity - 0.6f)
            val color = if (DanmuHelper.useRandomColor()) {
                DanmuHelper.randomColor()
            } else {
                ((0xFF000000L or values[3].toLong()) and 0xFFFFFFFFL).toInt()
            }
            item.setTime(time)
            item.setTimer(mTimer)
            item.textSize = size
            item.textColor = color
            item.textShadowColor = if (color <= Color.BLACK) Color.WHITE else Color.BLACK
            item.flags = mContext.mGlobalFlagValues
            item.index = index++
            DanmakuUtils.fillText(item, decodeXmlString(data.text))
            if (item.type == BaseDanmaku.TYPE_SPECIAL
                && data.text.startsWith("[")
                && data.text.endsWith("]")
                && !setSpecial(item)
            ) {
                return null
            }
            return item
        } catch (ignored: Throwable) {
            return null
        }
    }

    private fun setSpecial(item: BaseDanmaku): Boolean {
        val textArr: Array<String>
        try {
            val jsonArray = JSONArray(item.text)
            textArr = Array(jsonArray.length()) { jsonArray.getString(it) }
        } catch (e: JSONException) {
            return false
        }
        if (textArr.size < 5 || TextUtils.isEmpty(textArr[4])) return false
        try {
            DanmakuUtils.fillText(item, textArr[4])
            var beginX = textArr[0].toFloat()
            var beginY = textArr[1].toFloat()
            var endX = beginX
            var endY = beginY
            val alphaArr = textArr[2].split("-")
            val beginAlpha = (AlphaValue.MAX * alphaArr[0].toFloat()).toInt()
            val endAlpha = if (alphaArr.size > 1) {
                (AlphaValue.MAX * alphaArr[1].toFloat()).toInt()
            } else {
                beginAlpha
            }
            val alphaDuration = (textArr[3].toFloat() * 1000).toLong()
            var translationDuration = alphaDuration
            var translationStartDelay = 0L
            var rotateY = 0f
            var rotateZ = 0f
            if (textArr.size >= 7) {
                rotateZ = textArr[5].toFloat()
                rotateY = textArr[6].toFloat()
            }
            if (textArr.size >= 11) {
                endX = textArr[7].toFloat()
                endY = textArr[8].toFloat()
                if (!TextUtils.isEmpty(textArr[9])) translationDuration = textArr[9].toLong()
                if (!TextUtils.isEmpty(textArr[10])) translationStartDelay = textArr[10].toFloat().toLong()
            }
            if (isPercentageNumber(textArr[0])) beginX *= DanmakuFactory.BILI_PLAYER_WIDTH
            if (isPercentageNumber(textArr[1])) beginY *= DanmakuFactory.BILI_PLAYER_HEIGHT
            if (textArr.size >= 8 && isPercentageNumber(textArr[7])) endX *= DanmakuFactory.BILI_PLAYER_WIDTH
            if (textArr.size >= 9 && isPercentageNumber(textArr[8])) endY *= DanmakuFactory.BILI_PLAYER_HEIGHT
            item.duration = Duration(alphaDuration)
            item.rotationZ = rotateZ
            item.rotationY = rotateY
            mContext.mDanmakuFactory.fillTranslationData(
                item, beginX, beginY, endX, endY,
                translationDuration, translationStartDelay, scaleX, scaleY
            )
            mContext.mDanmakuFactory.fillAlphaData(item, beginAlpha, endAlpha, alphaDuration)
            if (textArr.size >= 12 && "true".equals(textArr[11], ignoreCase = true)) {
                item.textShadowColor = Color.TRANSPARENT
            }
            if (textArr.size >= 14) {
                (item as SpecialDanmaku).isQuadraticEaseOut = "0" == textArr[13]
            }
            if (textArr.size >= 15 && !TextUtils.isEmpty(textArr[14])) {
                fillLinePath(item, textArr[14])
            }
            return true
        } catch (ignored: Throwable) {
            return false
        }
    }

    private fun fillLinePath(item: BaseDanmaku, motionPathString: String) {
        val motionPath = motionPathString.substring(1)
        if (TextUtils.isEmpty(motionPath)) return
        val pointStrArray = motionPath.split("L")
        val points = Array(pointStrArray.size) { FloatArray(2) }
        for (i in pointStrArray.indices) {
            val pointArray = pointStrArray[i].split(",")
            if (pointArray.size < 2) return
            points[i][0] = pointArray[0].toFloat()
            points[i][1] = pointArray[1].toFloat()
        }
        DanmakuFactory.fillLinePathData(item, points, scaleX, scaleY)
    }

    private fun isPercentageNumber(number: String?): Boolean {
        return number != null && number.contains(".")
    }

    private fun decodeXmlString(text: String?): String {
        if (TextUtils.isEmpty(text)) return ""
        val source = text!!
        if (!source.contains('&')) return source
        return source.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&gt;", ">")
            .replace("&lt;", "<")
    }

    companion object {
        private const val HTTP_TIMEOUT_MS = 20 * 1000L
        private const val INITIAL_BATCH_SIZE = 500
        private const val APPEND_BATCH_SIZE = 1000

        private const val CACHE_DIR_NAME = "danmucache"
        private const val CACHE_TTL_MS = 12 * 60 * 60 * 1000L
        private const val CACHE_MAX_FILES = 16
        /** 内存缓存按字符数计（约 8MB），可同时容纳若干集弹幕 */
        private const val CACHE_MAX_CHARS = 4 * 1024 * 1024

        private val CACHE = object : LruCache<String, String>(CACHE_MAX_CHARS) {
            override fun sizeOf(key: String, value: String): Int = value.length
        }

        /** 起播前先把弹幕内容下载进缓存，等视频可播时直接解析，省掉一次网络等待 */
        @JvmStatic
        fun prefetch(input: String?) {
            val source = if (input == null) "" else input.trim()
            if (source.isEmpty() || !source.startsWith("http")) return
            if (readCache(source) != null) return
            try {
                val request = Request.Builder().url(source).get().build()
                HTTP_CLIENT.newCall(request).execute().use { response ->
                    val content = readBody(response)
                    if (content.isNotEmpty()) {
                        LOG.i("echo-danmu prefetch length: " + content.length)
                        saveCache(source, content)
                    }
                }
            } catch (ignored: Throwable) {
            }
        }

        private fun readCache(url: String): String? {
            val cached = CACHE.get(url)
            if (!cached.isNullOrEmpty()) return cached
            return try {
                val file = cacheFile(url) ?: return null
                if (!file.exists()) return null
                if (System.currentTimeMillis() - file.lastModified() > CACHE_TTL_MS) {
                    file.delete()
                    return null
                }
                val content = file.readText()
                if (content.isEmpty()) {
                    file.delete()
                    return null
                }
                CACHE.put(url, content)
                content
            } catch (ignored: Throwable) {
                null
            }
        }

        private fun saveCache(url: String, content: String) {
            CACHE.put(url, content)
            try {
                val dir = cacheDir()
                if (!dir.exists() && !dir.mkdirs()) return
                val file = cacheFile(url) ?: return
                val tmp = File(dir, file.name + ".tmp")
                tmp.writeText(content)
                file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
                trimCache(dir)
            } catch (ignored: Throwable) {
            }
        }

        private fun cacheDir(): File = File(FileUtils.getCachePath() + "/" + CACHE_DIR_NAME)

        private fun cacheFile(url: String): File? {
            val name = MD5.string2MD5(url) ?: return null
            return File(cacheDir(), name)
        }

        private fun trimCache(dir: File) {
            val files = dir.listFiles() ?: return
            if (files.size <= CACHE_MAX_FILES) return
            val sorted = files.sortedBy { it.lastModified() }
            for (index in 0 until sorted.size - CACHE_MAX_FILES) {
                sorted[index].delete()
            }
        }

        private fun readBody(response: okhttp3.Response): String {
            val body = response.body() ?: return ""
            var bytes = body.bytes()
            if (looksXml(bytes)) return String(bytes, Charsets.UTF_8)
            val encoding = response.header("Content-Encoding", "")
            if ("gzip".equals(encoding, ignoreCase = true)) {
                bytes = readAll(GZIPInputStream(ByteArrayInputStream(bytes)))
            } else if ("deflate".equals(encoding, ignoreCase = true)) {
                bytes = inflate(bytes)
            }
            return String(bytes, Charsets.UTF_8)
        }

        private fun looksXml(bytes: ByteArray?): Boolean {
            if (bytes == null) return false
            for (value in bytes) {
                val ch = (value.toInt() and 0xff).toChar()
                if (Character.isWhitespace(ch)) continue
                return ch == '<'
            }
            return false
        }

        private fun inflate(bytes: ByteArray): ByteArray {
            return try {
                readAll(InflaterInputStream(ByteArrayInputStream(bytes)))
            } catch (e: IOException) {
                val inflater = Inflater(true)
                try {
                    readAll(InflaterInputStream(ByteArrayInputStream(bytes), inflater))
                } finally {
                    inflater.end()
                }
            }
        }

        private fun readAll(input: InputStream): ByteArray {
            try {
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                }
                return output.toByteArray()
            } finally {
                input.close()
            }
        }

        private val TRUST_ALL_CERT: X509TrustManager = object : X509TrustManager {
            @Throws(CertificateException::class)
            override fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {
            }

            @Throws(CertificateException::class)
            override fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {
            }

            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> {
                return emptyArray()
            }
        }

        private val TRUST_ALL_HOSTNAME: HostnameVerifier = HostnameVerifier { _, _ -> true }

        @Volatile
        private var HTTP_CLIENT: OkHttpClient = buildHttpClient(false)

        @Volatile
        private var UNSAFE_HTTP_CLIENT: OkHttpClient = buildHttpClient(true)

        private fun buildHttpClient(unsafeSsl: Boolean): OkHttpClient {
            val base = OkGoHelper.getDefaultClient()
            val builder = if (base != null) {
                base.newBuilder()
            } else {
                OkHttpClient.Builder()
                    .proxySelector(OkGoHelper.proxySelector())
                    .proxyAuthenticator(OkGoHelper.proxyAuthenticator())
            }
            builder.readTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            builder.writeTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            builder.connectTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            builder.retryOnConnectionFailure(true)
            if (unsafeSsl) {
                val sslSocketFactory = SSLSocketFactoryCompat(TRUST_ALL_CERT)
                builder.sslSocketFactory(sslSocketFactory, TRUST_ALL_CERT)
                builder.hostnameVerifier(TRUST_ALL_HOSTNAME)
            }
            return builder.build()
        }

        @JvmStatic
        @Synchronized
        fun resetHttpClient() {
            HTTP_CLIENT = buildHttpClient(false)
            UNSAFE_HTTP_CLIENT = buildHttpClient(true)
        }
    }
}
