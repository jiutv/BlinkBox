package com.github.catvod.utils

import com.whl.quickjs.wrapper.QuickJSContext
import java.util.concurrent.CompletableFuture

/**
 * FongMi catvod `com.github.catvod.utils.Js` 的兼容实现。
 *
 * 使用 :spider 进程已有的 QuickJS 引擎，按需创建上下文；不引入 Node 运行时。
 */
class Js : AutoCloseable {

    private var context: QuickJSContext? = null

    @Synchronized
    @Throws(Exception::class)
    fun eval(source: String): String = eval(source, null)

    @Synchronized
    @Throws(Exception::class)
    fun eval(source: String, options: String?): String {
        val ctx = context ?: QuickJSContext.create().also { context = it }
        return ctx.evaluate(source)?.toString().orEmpty()
    }

    fun evalAsync(source: String, options: String?): CompletableFuture<String> =
        CompletableFuture.supplyAsync {
            runCatching { eval(source, options) }.getOrDefault("")
        }

    @Synchronized
    override fun close() {
        runCatching { context?.destroy() }
        context = null
    }
}
