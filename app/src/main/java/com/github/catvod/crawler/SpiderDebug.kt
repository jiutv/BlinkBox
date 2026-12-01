package com.github.catvod.crawler

import android.util.Log

/**
 * JAR 内常见的调试入口，输出统一写入独立进程日志。
 */
object SpiderDebug {

    private const val TAG = "BlinkSpider"

    @JvmStatic
    fun log(message: String?) {
        Log.d(TAG, message ?: "")
    }

    @JvmStatic
    fun log(tag: String?, message: String?) {
        Log.d(tag ?: TAG, message ?: "")
    }

    @JvmStatic
    fun log(message: String?, error: Throwable?) {
        Log.d(TAG, message ?: "", error)
    }

    @JvmStatic
    fun setDebug(enabled: Boolean) {
        // 日志级别由系统控制，这里保持签名兼容
    }
}
