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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * 主进程的 Spider 客户端：每次调用绑定一次 :spider 服务，拿到 JSON 后立即解绑。
 * 这样即使 JAR 崩溃，主进程也只会拿到一次失败结果。
 */
class SpiderClient(private val context: Context) {

    suspend fun call(
        jarPath: String,
        api: String,
        extend: String,
        action: String,
        configure: Bundle.() -> Unit = {},
    ): Result<String> {
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            invoke(jarPath, api, extend, action, configure)
        }
        return result ?: Result.failure(IllegalStateException("Spider 调用超时"))
    }

    private suspend fun invoke(
        jarPath: String,
        api: String,
        extend: String,
        action: String,
        configure: Bundle.() -> Unit,
    ): Result<String> = suspendCancellableCoroutine { continuation ->
        val appContext = context.applicationContext
        val id = UUID.randomUUID().toString()
        var bound = false
        var connection: ServiceConnection? = null

        fun unbind() {
            val current = connection ?: return
            if (bound) {
                bound = false
                runCatching { appContext.unbindService(current) }
            }
        }

        val replyMessenger = Messenger(
            Handler(Looper.getMainLooper()) { message ->
                if (message.what != SpiderProtocol.MSG_REPLY) return@Handler false
                val data = message.data ?: return@Handler false
                if (data.getString(SpiderProtocol.KEY_ID) != id) return@Handler false
                unbind()
                if (!continuation.isActive) return@Handler true
                if (data.getBoolean(SpiderProtocol.KEY_OK, false)) {
                    continuation.resume(Result.success(data.getString(SpiderProtocol.KEY_DATA).orEmpty()))
                } else {
                    val error = data.getString(SpiderProtocol.KEY_ERROR).orEmpty()
                    continuation.resume(Result.failure(IllegalStateException(error.ifBlank { "Spider 调用失败" })))
                }
                true
            },
        )

        val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) {
                    unbind()
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(IllegalStateException("Spider 服务为空")))
                    }
                    return
                }
                val request = Message.obtain(null, SpiderProtocol.MSG_CALL)
                val data = Bundle().apply {
                    putString(SpiderProtocol.KEY_ID, id)
                    putString(SpiderProtocol.KEY_JAR, jarPath)
                    putString(SpiderProtocol.KEY_API, api)
                    putString(SpiderProtocol.KEY_EXTEND, extend)
                    putString(SpiderProtocol.KEY_ACTION, action)
                    configure()
                }
                request.data = data
                request.replyTo = replyMessenger
                runCatching { Messenger(service).send(request) }
                    .onFailure { error ->
                        unbind()
                        if (continuation.isActive) continuation.resume(Result.failure(error))
                    }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (continuation.isActive) {
                    continuation.resume(Result.failure(IllegalStateException("Spider 进程已断开")))
                }
            }
        }
        connection = serviceConnection

        continuation.invokeOnCancellation { unbind() }

        val intent = Intent(appContext, SpiderService::class.java).apply {
            setAction(SpiderProtocol.ACTION_PING)
        }
        bound = runCatching {
            appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound && continuation.isActive) {
            continuation.resume(Result.failure(IllegalStateException("无法启动 Spider 进程")))
        }
    }

    private companion object {
        const val TIMEOUT_MS = 25_000L
    }
}
