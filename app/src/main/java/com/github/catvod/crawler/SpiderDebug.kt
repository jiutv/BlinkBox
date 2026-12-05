package com.github.catvod.crawler

import android.util.Log

/**
 * JAR 内常见的调试入口，输出统一写入独立进程日志。
 */
object SpiderDebug {

    private const val TAG = "BlinkSpider"

    /** 宿主初始化时临时挂上，用来捕获 JAR 自己吞掉的初始化错误。 */
    @Volatile
    var sink: ((String) -> Unit)? = null

    @JvmStatic
    fun log(message: String?) {
        val text = message ?: ""
        Log.d(TAG, text)
        sink?.invoke(text)
    }

    @JvmStatic
    fun log(tag: String?, message: String?) {
        val text = message ?: ""
        Log.d(tag ?: TAG, text)
        sink?.invoke(text)
    }

    @JvmStatic
    fun log(message: String?, error: Throwable?) {
        Log.d(TAG, message ?: "", error)
        sink?.invoke((message ?: "") + " " + (error ?: ""))
    }

    @JvmStatic
    fun setDebug(enabled: Boolean) {
        // 日志级别由系统控制，这里保持签名兼容
    }
}
