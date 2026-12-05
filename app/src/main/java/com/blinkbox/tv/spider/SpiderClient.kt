package com.blinkbox.tv.spider

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * 主进程的 Spider 客户端：每次调用绑定一次 :spider 服务，拿到 JSON 后立即解绑。
 *
 * 进程死亡（被看门狗结束、OOM、崩溃）时自动重绑一次，避免用户手动重试。
 */
class SpiderClient(private val context: Context) {

    suspend fun call(
        jarPath: String,
        sha256: String? = null,
        api: String,
        extend: String,
        action: String,
        configure: Bundle.() -> Unit = {},
        timeoutMs: Long = TIMEOUT_MS,
    ): Result<String> {
        var lastError: Throwable? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            val result = withTimeoutOrNull(timeoutMs) {
                invoke(jarPath, sha256, api, extend, action, configure, timeoutMs)
            } ?: Result.failure(IllegalStateException("Spider 调用超时"))

            if (result.isSuccess) return result
            lastError = result.exceptionOrNull()
            if (attempt == MAX_ATTEMPTS - 1 || !isProcessDeath(lastError)) return result
            Log.w(TAG, "Spider 进程中断，重试一次：${lastError?.message}")
        }
        return Result.failure(lastError ?: IllegalStateException("Spider 调用失败"))
    }

    /** 无需加载 JAR/JS 的进程内工具调用（如把 m3u8 内容存入代理服务）。 */
    suspend fun callUtility(
        action: String,
        timeoutMs: Long = UTILITY_TIMEOUT_MS,
        configure: Bundle.() -> Unit = {},
    ): Result<String> = call(
        jarPath = "",
        sha256 = "",
        api = "",
        extend = "",
        action = action,
        configure = configure,
        timeoutMs = timeoutMs,
    )

    private suspend fun invoke(
        jarPath: String,
        sha256: String?,
        api: String,
        extend: String,
        action: String,
        configure: Bundle.() -> Unit,
        timeoutMs: Long,
    ): Result<String> = suspendCancellableCoroutine { continuation ->
        val appContext = context.applicationContext
        val id = UUID.randomUUID().toString()
        var bound = false
        var settled = false
        var connection: ServiceConnection? = null
        var serviceMessenger: Messenger? = null

        fun unbind() {
            val current = connection ?: return
            if (bound) {
                bound = false
                runCatching { appContext.unbindService(current) }
            }
        }

        fun finish(result: Result<String>) {
            if (settled) return
            settled = true
            if (continuation.isActive) continuation.resume(result)
        }

        val replyHandler = Handler(Looper.getMainLooper()) { message ->
            if (message.what != SpiderProtocol.MSG_REPLY) return@Handler false
            val data = message.data ?: return@Handler false
            if (data.getString(SpiderProtocol.KEY_ID) != id) return@Handler false
            unbind()
            if (data.getBoolean(SpiderProtocol.KEY_OK, false)) {
                finish(Result.success(data.getString(SpiderProtocol.KEY_DATA).orEmpty()))
            } else {
                val error = data.getString(SpiderProtocol.KEY_ERROR).orEmpty()
                finish(Result.failure(IllegalStateException(error.ifBlank { "Spider 调用失败" })))
            }
            true
        }

        val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) {
                    unbind()
                    finish(Result.failure(IllegalStateException("Spider 服务为空")))
                    return
                }
                val request = Message.obtain(null, SpiderProtocol.MSG_CALL)
                request.data = Bundle().apply {
                    putInt(SpiderProtocol.KEY_PROTOCOL, SpiderProtocol.PROTOCOL_VERSION)
                    putString(SpiderProtocol.KEY_ID, id)
                    putString(SpiderProtocol.KEY_JAR, jarPath)
                    putString(SpiderProtocol.KEY_SHA256, sha256.orEmpty())
                    putString(SpiderProtocol.KEY_API, api)
                    putString(SpiderProtocol.KEY_EXTEND, extend)
                    putString(SpiderProtocol.KEY_ACTION, action)
                    putLong(SpiderProtocol.KEY_DEADLINE_MS, deadlineMs(timeoutMs))
                    // :spider 是独立进程，DoH 开关不会自动同步过去
                    putBoolean(SpiderProtocol.KEY_DOH, com.blinkbox.tv.data.DohResolver.isEnabled())
                    putString(
                        SpiderProtocol.KEY_DOH_SERVERS,
                        com.blinkbox.tv.data.DohResolver.configuredServers().joinToString("\n"),
                    )
                    configure()
                }
                val target = Messenger(service)
                serviceMessenger = target
                request.replyTo = Messenger(replyHandler)
                runCatching { target.send(request) }
                    .onFailure { error ->
                        unbind()
                        finish(Result.failure(error))
                    }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                unbind()
                finish(Result.failure(IllegalStateException("Spider 进程已断开")))
            }

            override fun onBindingDied(name: ComponentName?) {
                unbind()
                finish(Result.failure(IllegalStateException("Spider 进程已结束")))
            }
        }
        connection = serviceConnection

        continuation.invokeOnCancellation {
            // 超时/切页时通知 :spider 丢弃排队中的调用，别让慢源继续占着队列
            serviceMessenger?.let { target ->
                runCatching {
                    target.send(
                        Message.obtain(null, SpiderProtocol.MSG_CANCEL).apply {
                            data = Bundle().apply { putString(SpiderProtocol.KEY_ID, id) }
                        },
                    )
                }
            }
            unbind()
        }

        val intent = Intent(appContext, SpiderService::class.java).apply {
            this.action = SpiderProtocol.ACTION_PING
        }
        bound = runCatching {
            appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound) {
            finish(Result.failure(IllegalStateException("无法启动 Spider 进程")))
        }
    }

    private fun isProcessDeath(error: Throwable?): Boolean {
        var current = error
        while (current != null) {
            if (current is RemoteException) return true
            val message = current.message.orEmpty()
            if (message.contains("进程已断开") || message.contains("binder", true) ||
                message.contains("DEAD_OBJECT", true)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun deadlineMs(timeoutMs: Long): Long =
        (timeoutMs - WATCHDOG_MARGIN_MS).coerceAtLeast(MIN_DEADLINE_MS)

    private companion object {
        const val TAG = "BlinkSpiderClient"
        const val TIMEOUT_MS = 25_000L
        const val UTILITY_TIMEOUT_MS = 8_000L
        const val MAX_ATTEMPTS = 2
        const val WATCHDOG_MARGIN_MS = 1_000L
        const val MIN_DEADLINE_MS = 3_000L
    }
}
