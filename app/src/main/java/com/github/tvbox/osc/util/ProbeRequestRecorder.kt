package com.github.tvbox.osc.util

import android.os.SystemClock
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Collections

/**
 * 深度体检时抓取 Spider / 解析脚本经统一 OkHttp 客户端发出的真实请求。
 * 仅记录当前线程激活的采集会话，普通业务请求不受影响。
 */
object ProbeRequestRecorder {

    data class Captured(
        val method: String,
        val url: String,
        val status: Int,
        val elapsedMs: Long,
        val bytes: Long,
        val error: String
    ) {
        val ok: Boolean get() = error.isEmpty() && status in 200..399
    }

    class Session {
        val requests: MutableList<Captured> = Collections.synchronizedList(ArrayList())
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
        try {
            val response = chain.proceed(request)
            val length = try {
                response.body()?.contentLength() ?: 0L
            } catch (_: Throwable) {
                0L
            }
            session.requests.add(
                Captured(
                    method = request.method(),
                    url = request.url().toString(),
                    status = response.code(),
                    elapsedMs = SystemClock.elapsedRealtime() - start,
                    bytes = if (length > 0) length else 0L,
                    error = ""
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
                    error = th.message ?: th.javaClass.simpleName
                )
            )
            throw th
        }
    }
}
