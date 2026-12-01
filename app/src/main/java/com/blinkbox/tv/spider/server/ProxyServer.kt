package com.blinkbox.tv.spider.server

import android.content.Context
import android.util.Log

import com.github.catvod.Proxy
import com.github.catvod.crawler.JsLoader

import java.io.File
import java.io.IOException

/**
 * :spider 进程内的代理服务启动器，逻辑对齐 AVBox ControlManager：
 * 从 9978 开始尝试端口，被占用则顺延，成功后把实际端口写回 [Proxy]。
 */
object ProxyServer {

    private const val TAG = "BlinkProxy"

    private const val SOCKET_READ_TIMEOUT_MS = 10_000

    private const val MAX_PORT = 9999

    @Volatile
    private var server: RemoteServer? = null

    @Volatile
    private var hostContext: Context? = null

    fun start(context: Context, jsLoader: JsLoader) {
        if (server?.isStarting() == true) return
        val appContext = context.applicationContext
        hostContext = appContext
        do {
            val candidate = RemoteServer.serverPort
            val current = RemoteServer(candidate, appContext, jsLoader)
            server = current
            try {
                current.start(SOCKET_READ_TIMEOUT_MS, true)
                Proxy.set(candidate)
                runCatching { portFile(appContext).writeText(candidate.toString()) }
                Log.i(TAG, "本地代理服务已启动：http://127.0.0.1:$candidate")
                return
            } catch (e: IOException) {
                Log.w(TAG, "端口 $candidate 被占用，尝试下一个：${e.message}")
                runCatching { current.stop() }
                RemoteServer.serverPort = candidate + 1
            }
        } while (RemoteServer.serverPort < MAX_PORT)
        server = null
        Log.e(TAG, "本地代理服务启动失败：没有可用端口")
    }

    fun stop() {
        runCatching { server?.stop() }
        server = null
        runCatching { hostContext?.let { portFile(it).delete() } }
    }

    fun isRunning(): Boolean = server?.isStarting() == true

    private fun portFile(context: Context): File = File(context.filesDir, "spider_proxy_port")
}
