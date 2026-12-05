package com.github.catvod.utils

import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.function.Function

/**
 * 与 FongMi `com.github.catvod.utils.Dialog` 对齐的对话框桥接。
 *
 * 内核不直接创建 UI：宿主（主进程）通过 [handler] 注册实现，
 * JAR 调用 [Spider.dialog] 时在这里阻塞等待用户操作结果。
 */
class Dialog : AutoCloseable {

    private val requests =
        ConcurrentHashMap.newKeySet<CompletableFuture<String?>>()

    @Volatile
    private var closed = false

    @Throws(Exception::class)
    fun show(options: JSONObject?): JSONObject? = show(options, null)

    @Throws(Exception::class)
    fun show(options: JSONObject?, callback: Callback?): JSONObject? {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw IllegalStateException("Dialog.show requires a worker thread")
        }
        if (options == null) throw IllegalArgumentException("Dialog options are required")
        if (closed) throw IllegalStateException("Dialog owner is closed")
        val bridge = handler ?: throw UnsupportedOperationException(
            "Dialog requires a host UI bridge",
        )

        val actions = LinkedBlockingQueue<Runnable>()
        val listener: Function<JSONObject, CompletableFuture<String>>? =
            callback?.let { value ->
                Function { event -> enqueue(actions, value, event) }
            }
        val source = bridge.show(options, listener)
        requests.add(source)
        source.whenComplete { _, _ ->
            requests.remove(source)
            actions.add(Runnable {})
        }
        if (closed) source.cancel(true)
        try {
            while (!source.isDone) {
                val action = actions.take()
                if (!source.isDone) action.run()
            }
            return source.get()?.let { JSONObject(it) }
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw error
        } finally {
            if (!source.isDone) source.cancel(true)
        }
    }

    override fun close() {
        closed = true
        for (request in requests) request.cancel(true)
        requests.clear()
    }

    fun interface Handler {
        fun show(
            options: JSONObject,
            callback: Function<JSONObject, CompletableFuture<String>>?,
        ): CompletableFuture<String?>
    }

    fun interface Callback {
        @Throws(Exception::class)
        fun onAction(event: JSONObject): JSONObject?
    }

    private fun enqueue(
        actions: LinkedBlockingQueue<Runnable>,
        callback: Callback,
        event: JSONObject,
    ): CompletableFuture<String> {
        val result = CompletableFuture<String>()
        actions.add(Runnable { invoke(callback, event, result) })
        return result
    }

    private fun invoke(
        callback: Callback,
        event: JSONObject,
        result: CompletableFuture<String>,
    ) {
        if (result.isDone) return
        try {
            val update = callback.onAction(event)
            result.complete(update?.toString())
        } catch (error: Exception) {
            result.completeExceptionally(error)
        } catch (error: Error) {
            result.completeExceptionally(error)
        }
    }

    companion object {

        /** 宿主注册的 UI 对话框实现；为空时说明当前进程没有 UI 能力。 */
        @JvmField
        @Volatile
        var handler: Handler? = null
    }
}
