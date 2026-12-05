package com.github.catvod.net

import android.util.Log
import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * 与 FongMi `com.github.catvod.net.NetSocket` 对齐的长连接封装。
 * 通过 [Net.connect] 创建，Listener 会收到 open/message/retry/error/close 事件。
 *
 * 行为对齐参考实现：
 * - `reconnect=true` 时对可恢复错误做指数退避重连（1s 起步，30s 封顶，
 *   连接稳定 30s 以上后退避重置）；
 * - `idle` 毫秒内无消息则按接收超时处理并可重连；
 * - 连接建立也有 `timeout` 截止时间，超时同样走可恢复重连；
 * - Listener 回调串行分发，避免重连与消息回调重入。
 */
class NetSocket internal constructor(
    private val url: String,
    private val options: NetOptions,
    listener: Listener,
    private val cookieSaver: ((Response) -> Unit)? = null,
) : AutoCloseable {

    fun interface Listener {
        fun accept(socket: NetSocket, event: Event)
    }

    private val idleTimeoutNs = TimeUnit.MILLISECONDS.toNanos(options.getIdle().toLong())
    private val events = ArrayDeque<Event>()

    private var listenerRef: Listener? = listener
    private var client: OkHttpClient? = null
    private var request: Request? = null

    @Volatile
    private var socket: WebSocket? = null

    private var deadline: ScheduledFuture<*>? = null
    private var retry: ScheduledFuture<*>? = null
    private var retryDelayMs = RETRY_DELAY_MS
    private var openedAtNs = 0L
    private var receivedAtNs = 0L
    private var generation = 0
    private var opened = false
    private var dispatching = false

    @Volatile
    private var closing = false

    @Volatile
    private var finished = false

    @Synchronized
    internal fun start(client: OkHttpClient, request: Request) {
        if (finished) return
        this.client = client
        this.request = request
        connect(request)
    }

    private fun connect(request: Request) {
        val current = client ?: return
        val token = ++generation
        scheduleTimeout(token, TimeUnit.MILLISECONDS.toNanos(options.getTimeout().toLong()))
        socket = current.newWebSocket(request, Callback(token))
    }

    private fun scheduleTimeout(token: Int, delayNs: Long) {
        deadline?.cancel(false)
        deadline = SCHEDULER.schedule({
            client?.dispatcher?.executorService()?.execute { timeout(token) }
        }, delayNs, TimeUnit.NANOSECONDS)
    }

    private fun reconnect() {
        try {
            synchronized(this) {
                if (closing || finished) return
                retry = null
                val pending = request
                if (pending == null) {
                    finish(1006, "", "WebSocket request missing")
                    return
                }
                try {
                    connect(pending)
                } catch (error: Exception) {
                    finish(1006, "", Net.Result.failure(error).error)
                }
            }
        } finally {
            dispatch()
        }
    }

    private fun isCurrent(token: Int): Boolean = !finished && generation == token

    fun send(text: String): Boolean {
        val current = socket
        return !closing && !finished && current != null && current.send(text)
    }

    fun send(bytes: ByteArray): Boolean {
        val current = socket
        return !closing && !finished && current != null && current.send(bytes.toByteString())
    }

    override fun close() {
        try {
            synchronized(this) {
                if (closing || finished) return
                if (!opened) {
                    finish(1001, "Canceled", null)
                } else {
                    closing = true
                    deadline?.cancel(false)
                    runCatching { socket?.close(1000, "") }
                }
            }
        } finally {
            dispatch()
        }
    }

    fun cancel() {
        try {
            finish(1001, "Canceled", null)
        } finally {
            dispatch()
        }
    }

    private fun open(token: Int, webSocket: WebSocket, response: Response) {
        synchronized(this) {
            if (!isCurrent(token)) {
                runCatching { webSocket.cancel() }
                return
            }
            socket = webSocket
            opened = true
            openedAtNs = System.nanoTime()
            receivedAtNs = openedAtNs
            deadline?.cancel(false)
            if (idleTimeoutNs > 0) scheduleTimeout(token, idleTimeoutNs)
            try {
                runCatching { cookieSaver?.invoke(response) }
                val message = options.message()
                if (!message.isNullOrEmpty() && !webSocket.send(message)) {
                    throw IOException("WebSocket send failed")
                }
                events.add(Event("open", null, 101, null, null))
            } catch (error: Exception) {
                finish(1006, "", Net.Result.failure(error).error)
            }
        }
    }

    private fun message(token: Int, content: Any) {
        synchronized(this) {
            if (closing || !isCurrent(token)) return
            if (idleTimeoutNs > 0) receivedAtNs = System.nanoTime()
            events.add(Event("message", content, 0, null, null))
        }
    }

    private fun closing(token: Int, webSocket: WebSocket, code: Int, reason: String) {
        synchronized(this) {
            if (isCurrent(token)) runCatching { webSocket.close(code, reason) }
        }
    }

    private fun failed(token: Int, error: Throwable, response: Response?) {
        synchronized(this) {
            if (!isCurrent(token)) {
                runCatching { response?.close() }
                return
            }
            var message = Net.Result.failure(error).error
            var recoverable = isRecoverable(error)
            if (response != null) {
                runCatching {
                    cookieSaver?.invoke(response)
                    message = "WebSocket handshake failed (HTTP ${response.code})"
                    recoverable = response.code == 408 ||
                        response.code == 425 ||
                        response.code == 429 ||
                        response.code in 500..599
                }.onFailure {
                    message = Net.Result.failure(it).error
                    recoverable = false
                }
                runCatching { response.close() }
            }
            disconnected(token, 1006, "", message, recoverable)
        }
    }

    private fun isRecoverable(error: Throwable): Boolean {
        if (error !is IOException ||
            error is ProtocolException ||
            error is SSLPeerUnverifiedException
        ) {
            return false
        }
        return error !is SSLHandshakeException || error.cause !is CertificateException
    }

    private fun disconnected(
        token: Int,
        code: Int,
        reason: String,
        error: String?,
        recoverable: Boolean,
    ) {
        synchronized(this) {
            if (!isCurrent(token)) return
            if (!closing && options.isReconnect() && recoverable) {
                scheduleReconnect(code, reason, error)
            } else {
                finish(code, reason, error)
            }
        }
    }

    private fun scheduleReconnect(code: Int, reason: String, error: String?) {
        if (opened && System.nanoTime() - openedAtNs >= TimeUnit.MILLISECONDS.toNanos(MAX_RETRY_DELAY_MS)) {
            retryDelayMs = RETRY_DELAY_MS
        }
        generation++
        opened = false
        deadline?.cancel(false)
        val previous = socket
        socket = null
        runCatching { previous?.cancel() }
        val delay = retryDelayMs
        retry = SCHEDULER.schedule({
            client?.dispatcher?.executorService()?.execute { reconnect() }
        }, delay, TimeUnit.MILLISECONDS)
        retryDelayMs = minOf(retryDelayMs * 2, MAX_RETRY_DELAY_MS)
        events.add(Event("retry", null, code, reason, error))
    }

    private fun timeout(token: Int) {
        try {
            synchronized(this) {
                if (closing || !isCurrent(token)) return
                if (opened) {
                    if (idleTimeoutNs == 0L) return
                    val remainingNs = idleTimeoutNs - (System.nanoTime() - receivedAtNs)
                    if (remainingNs > 0) {
                        scheduleTimeout(token, remainingNs)
                        return
                    }
                }
                val error = if (opened) {
                    "WebSocket receive timeout"
                } else {
                    Net.Result.failure(SocketTimeoutException()).error
                }
                disconnected(token, 1006, "", error, true)
            }
        } finally {
            dispatch()
        }
    }

    private fun finish(code: Int, reason: String, error: String?) {
        synchronized(this) {
            if (finished) return
            finished = true
            generation++
            deadline?.cancel(false)
            retry?.cancel(false)
            if (error != null) events.add(Event("error", null, 0, null, error))
            events.add(Event("close", null, code, reason, null))
            val previous = socket
            socket = null
            runCatching { previous?.cancel() }
        }
    }

    private fun dispatch() {
        synchronized(this) {
            if (dispatching) return
            dispatching = true
        }
        var failure: Throwable? = null
        while (true) {
            val pair = synchronized(this) {
                val event = events.poll()
                if (event == null) {
                    dispatching = false
                    null
                } else {
                    event to listenerRef
                }
            } ?: break
            failure = deliverEvent(pair.second, pair.first, failure)
        }
        val error = failure ?: return
        if (error is RuntimeException) throw error
        if (error is Error) throw error
    }

    private fun deliverEvent(callback: Listener?, event: Event, failure: Throwable?): Throwable? {
        if (callback == null) return failure
        var current = failure
        try {
            callback.accept(this, event)
        } catch (error: Throwable) {
            runCatching { Log.w(TAG, "WebSocket listener failed", error) }
            try {
                finish(1006, "", Net.Result.failure(error).error)
            } catch (closingError: Throwable) {
                if (current == null) {
                    current = closingError
                } else if (current !== closingError) {
                    current.addSuppressed(closingError)
                }
            }
        } finally {
            if (event.type == "close") {
                synchronized(this) { listenerRef = null }
            }
        }
        return current
    }

    private inner class Callback(private val token: Int) : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            try {
                open(token, webSocket, response)
            } finally {
                dispatch()
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            message(token, text)
            dispatch()
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            message(token, bytes.toByteArray())
            dispatch()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closing(token, webSocket, code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            disconnected(
                token,
                code,
                reason,
                null,
                code == 1000 || code == 1001 || code == 1011 || code == 1012 || code == 1013,
            )
            dispatch()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            failed(token, t, response)
            dispatch()
        }
    }

    class Event internal constructor(
        @JvmField val type: String,
        @JvmField val content: Any?,
        @JvmField val code: Int,
        @JvmField val reason: String?,
        @JvmField val error: String?,
    ) {

        @JvmField
        val binary: Boolean = content is ByteArray

        fun parts(): Array<Any?> {
            val metadata = JsonObject()
            metadata.addProperty("type", type)
            if (type == "message") metadata.addProperty("binary", binary)
            if (type == "open" || type == "close" || type == "retry") {
                metadata.addProperty("code", code)
            }
            if (reason != null) metadata.addProperty("reason", reason)
            if (error != null) metadata.addProperty("error", error)
            return arrayOf(metadata.toString(), content)
        }
    }

    companion object {

        private const val TAG = "NetSocket"
        private const val RETRY_DELAY_MS = 1000L
        private const val MAX_RETRY_DELAY_MS = 30000L

        private val SCHEDULER: ScheduledExecutorService =
            Executors.newScheduledThreadPool(2) { runnable ->
                Thread(runnable, "catvod-websocket").apply { isDaemon = true }
            }
    }
}
