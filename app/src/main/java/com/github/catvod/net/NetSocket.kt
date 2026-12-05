package com.github.catvod.net

import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * 与 FongMi `com.github.catvod.net.NetSocket` 对齐的长连接封装。
 * 通过 [Net.connect] 创建，Listener 会收到 open/message/error/close 事件。
 */
class NetSocket internal constructor(
    private val url: String,
    private val options: NetOptions,
    private val listener: Listener,
) : AutoCloseable {

    fun interface Listener {
        fun accept(socket: NetSocket, event: Event)
    }

    private var socket: WebSocket? = null

    @Volatile
    private var closed = false

    internal fun start(client: OkHttpClient, request: Request) {
        socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val message = options.message()
                    if (!message.isNullOrEmpty()) webSocket.send(message)
                    deliver(Event("open", null, 101, null, null))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    deliver(Event("message", text, 0, null, null))
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    deliver(Event("message", bytes.toByteArray(), 0, null, null))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    runCatching { webSocket.close(code, reason) }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    deliver(Event("close", null, code, reason, null))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val message = t.message ?: t.javaClass.simpleName
                    deliver(Event("error", null, 0, null, message))
                    deliver(Event("close", null, 1006, "", null))
                }
            },
        )
    }

    fun send(text: String): Boolean {
        if (closed) return false
        return socket?.send(text) == true
    }

    fun send(bytes: ByteArray): Boolean {
        if (closed) return false
        return socket?.send(bytes.toByteString()) == true
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { socket?.close(1000, "") }
    }

    fun cancel() {
        closed = true
        runCatching { socket?.cancel() }
    }

    private fun deliver(event: Event) {
        runCatching { listener.accept(this, event) }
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
}
