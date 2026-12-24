package com.github.tvbox.osc.util

import android.os.SystemClock
import java.util.Collections
import java.util.Locale
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer

/**
 * 深度体检 / 请求日志抓取：采集 Spider / 解析脚本经统一 OkHttp 客户端发出的真实请求。
 * 仅记录当前线程激活的采集会话，普通业务请求不受影响。
 *
 * 记录内容尽量贴近手写 Java 爬虫所需：完整 URL、Query 参数、请求头、请求体、
 * 响应 Content-Type 与响应体预览（使用 peekBody 不消耗 Spider 原本要读的响应体）。
 */
object ProbeRequestRecorder {

    /** 请求体 / 请求头 / 响应预览最大字符数 */
    private const val MAX_TEXT_CHARS = 6000

    /** 响应体预览最大字节数（peekBody 不会消费原响应体） */
    private const val MAX_PREVIEW_BYTES = 6000L

    data class Captured(
        val method: String,
        val url: String,
        val status: Int,
        val elapsedMs: Long,
        val bytes: Long,
        val error: String,
        val phase: String = "",
        val query: String = "",
        val requestHeaders: String = "",
        val requestBody: String = "",
        val contentType: String = "",
        val responsePreview: String = ""
    ) {
        val ok: Boolean get() = error.isEmpty() && status in 200..399
    }

    class Session {
        val requests: MutableList<Captured> = Collections.synchronizedList(ArrayList())

        @Volatile
        var phase: String = ""
    }

    private val current = ThreadLocal<Session?>()

    fun start(): Session {
        val session = Session()
        current.set(session)
        return session
    }

    fun stop() {
        current.remove()
    }

    /** 标记当前采集阶段（初始化 / 首页 / 分类 / 详情 / 搜索），用于在日志中标注请求归属 */
    fun markPhase(session: Session, phase: String) {
        session.phase = phase
    }

    fun snapshot(session: Session): List<Captured> = synchronized(session.requests) {
        ArrayList(session.requests)
    }

    fun interceptor(): Interceptor = Interceptor { chain ->
        val session = current.get()
        if (session == null) {
            return@Interceptor chain.proceed(chain.request())
        }
        val request = chain.request()
        val start = SystemClock.elapsedRealtime()
        val phase = session.phase
        val query = formatQuery(request)
        val headers = formatHeaders(request)
        val requestBody = readRequestBody(request)
        try {
            val response = chain.proceed(request)
            val length = try {
                response.body()?.contentLength() ?: 0L
            } catch (_: Throwable) {
                0L
            }
            val contentType = response.header("Content-Type").orEmpty()
            val preview = previewResponse(response, contentType)
            session.requests.add(
                Captured(
                    method = request.method(),
                    url = request.url().toString(),
                    status = response.code(),
                    elapsedMs = SystemClock.elapsedRealtime() - start,
                    bytes = if (length > 0) length else preview.byteSize,
                    error = "",
                    phase = phase,
                    query = query,
                    requestHeaders = headers,
                    requestBody = requestBody,
                    contentType = contentType,
                    responsePreview = preview.text
                )
            )
            response
        } catch (th: Throwable) {
            session.requests.add(
                Captured(
                    method = request.method(),
                    url = request.url().toString(),
                    status = 0,
                    elapsedMs = SystemClock.elapsedRealtime() - start,
                    bytes = 0L,
                    error = th.message ?: th.javaClass.simpleName,
                    phase = phase,
                    query = query,
                    requestHeaders = headers,
                    requestBody = requestBody
                )
            )
            throw th
        }
    }

    private fun formatHeaders(request: Request): String {
        return try {
            val headers = request.headers()
            if (headers.size() == 0) return ""
            val sb = StringBuilder()
            for (i in 0 until headers.size()) {
                if (i > 0) sb.append('\n')
                sb.append(headers.name(i)).append(": ").append(headers.value(i))
            }
            sb.toString().take(MAX_TEXT_CHARS)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun formatQuery(request: Request): String {
        return try {
            val url = request.url()
            val names = url.queryParameterNames()
            if (names.isEmpty()) return ""
            val sb = StringBuilder()
            for (name in names) {
                val values = url.queryParameterValues(name)
                if (values == null || values.isEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(name).append(" = ")
                } else {
                    for (value in values) {
                        if (sb.isNotEmpty()) sb.append('\n')
                        sb.append(name).append(" = ").append(value ?: "")
                    }
                }
            }
            sb.toString().take(MAX_TEXT_CHARS)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun readRequestBody(request: Request): String {
        val body = request.body() ?: return ""
        return try {
            val buffer = Buffer()
            body.writeTo(buffer)
            val size = buffer.size()
            if (size <= 0L) return ""
            val charset = try {
                body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            } catch (_: Throwable) {
                Charsets.UTF_8
            }
            val take = minOf(size, MAX_TEXT_CHARS.toLong()).toInt()
            val text = buffer.readString(take.toLong(), charset)
            if (size > take) "$text\n…（请求体已截断，共 ${size}B）" else text
        } catch (th: Throwable) {
            "（无法读取请求体: ${th.message ?: th.javaClass.simpleName}）"
        }
    }

    private data class Preview(val text: String, val byteSize: Long)

    private fun previewResponse(response: Response, contentType: String): Preview {
        if (isBinaryType(contentType)) {
            return Preview("（二进制内容 ${contentType.ifEmpty { "unknown" }}，不做文本预览）", 0L)
        }
        return try {
            val peek = response.peekBody(MAX_PREVIEW_BYTES) ?: return Preview("", 0L)
            val size = peek.contentLength()
            val raw = peek.string()
            val trimmed = raw.take(MAX_TEXT_CHARS)
            if (looksBinary(trimmed)) {
                return Preview("（疑似二进制内容 ${contentType.ifEmpty { "unknown" }}，不做文本预览）", size)
            }
            val suffix = if (size >= MAX_PREVIEW_BYTES) "\n…（响应较长，仅预览前 ${MAX_PREVIEW_BYTES / 1024}KB）" else ""
            Preview(trimmed + suffix, size)
        } catch (th: Throwable) {
            Preview("（响应体预览失败: ${th.message ?: th.javaClass.simpleName}）", 0L)
        }
    }

    private fun isBinaryType(contentType: String): Boolean {
        val ct = contentType.substringBefore(';').trim().lowercase(Locale.US)
        if (ct.isEmpty()) return false
        if (ct.startsWith("text/")) return false
        if (ct.contains("json") || ct.contains("xml") || ct.contains("javascript") ||
            ct.contains("x-www-form-urlencoded") || ct.contains("html")
        ) {
            return false
        }
        return ct.startsWith("image/") || ct.startsWith("video/") || ct.startsWith("audio/") ||
            ct.startsWith("font/") || ct.startsWith("application/vnd.") ||
            ct.contains("octet-stream") || ct.contains("zip") || ct.contains("pdf") ||
            ct.contains("protobuf") || ct.contains("msgpack") || ct.contains("shockwave")
    }

    private fun looksBinary(text: String): Boolean {
        if (text.isEmpty()) return false
        var bad = 0
        for (ch in text) {
            if (ch == '\uFFFD' || (ch.code < 0x09 && ch != '\n' && ch != '\r' && ch != '\t')) {
                bad++
            }
        }
        return bad * 10 > text.length
    }
}
