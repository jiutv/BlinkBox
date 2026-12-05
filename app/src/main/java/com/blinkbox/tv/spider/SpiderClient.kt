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
import java.util.UUID
import kotlin.coroutines.resume

/**
 * 主进程的 Spider 客户端：每次调用绑定一次 :spider 服务，拿到 JSON 后立即解绑。
 *
 * 进程死亡（被看门狗结束、OOM、崩溃）时自动重绑一次，避免用户手动重试。
 */
class SpiderClient(private val context: Context) {

    /** 主进程 UI 实现方：收到 JAR 对话框请求后渲染界面并回传用户事件。 */
    interface DialogListener {
        fun show(
            dialogId: String,
            options: String,
            hasCallback: Boolean,
            sendEvent: (String) -> Unit,
            finish: (String?) -> Unit,
        ): DialogSession
    }

    interface DialogSession {
        fun update(patch: String?, error: String?)
        fun close()
    }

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
            val result = invoke(jarPath, sha256, api, extend, action, configure, timeoutMs)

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
        val dialogSessions = java.util.concurrent.ConcurrentHashMap<String, DialogSession>()
        val timeoutHandler = Handler(Looper.getMainLooper())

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
            closeDialogs()
            timeoutHandler.removeCallbacksAndMessages(null)
            if (continuation.isActive) continuation.resume(result)
        }

        val timeoutTask = Runnable {
            unbind()
            finish(Result.failure(IllegalStateException("Spider 调用超时")))
        }

        fun armTimeout() {
            timeoutHandler.removeCallbacks(timeoutTask)
            timeoutHandler.postDelayed(timeoutTask, timeoutMs)
        }

        fun sendDialog(what: Int, dialogId: String, key: String, value: String?) {
            serviceMessenger?.let { target ->
                runCatching {
                    target.send(
                        Message.obtain(null, what).apply {
                            data = Bundle().apply {
                                putString(SpiderProtocol.KEY_DIALOG_ID, dialogId)
                                putString(key, value)
                            }
                        },
                    )
                }
            }
        }

        fun closeDialogs() {
            dialogSessions.values.forEach { runCatching { it.close() } }
            dialogSessions.clear()
        }

        val replyHandler = Handler(Looper.getMainLooper()) { message ->
            when (message.what) {
                SpiderProtocol.MSG_DIALOG_SHOW -> {
                    timeoutHandler.removeCallbacks(timeoutTask)
                    val data = message.data ?: return@Handler false
                    val dialogId = data.getString(SpiderProtocol.KEY_DIALOG_ID)
                        ?: return@Handler false
                    val options = data.getString(SpiderProtocol.KEY_OPTIONS).orEmpty()
                    val hasCallback = data.getBoolean(SpiderProtocol.KEY_DIALOG_CALLBACK, false)
                    val listener = dialogListener
                    if (listener == null) {
                        sendDialog(
                            SpiderProtocol.MSG_DIALOG_FINISH,
                            dialogId,
                            SpiderProtocol.KEY_EVENT,
                            null,
                        )
                    } else {
                        dialogSessions[dialogId] = listener.show(
                            dialogId,
                            options,
                            hasCallback,
                            { event ->
                                sendDialog(
                                    SpiderProtocol.MSG_DIALOG_UPDATE,
                                    dialogId,
                                    SpiderProtocol.KEY_EVENT,
                                    event,
                                )
                            },
                            { result ->
                                dialogSessions.remove(dialogId)
                                armTimeout()
                                sendDialog(
                                    SpiderProtocol.MSG_DIALOG_FINISH,
                                    dialogId,
                                    SpiderProtocol.KEY_EVENT,
                                    result,
                                )
                            },
                        )
                    }
                    true
                }

                SpiderProtocol.MSG_DIALOG_RESULT -> {
                    val data = message.data ?: return@Handler false
                    val dialogId = data.getString(SpiderProtocol.KEY_DIALOG_ID)
                        ?: return@Handler false
                    dialogSessions[dialogId]?.update(
                        data.getString(SpiderProtocol.KEY_PATCH),
                        data.getString(SpiderProtocol.KEY_ERROR),
                    )
                    true
                }

                SpiderProtocol.MSG_DIALOG_CLOSE -> {
                    val dialogId = message.data
                        ?.getString(SpiderProtocol.KEY_DIALOG_ID)
                        ?: return@Handler false
                    dialogSessions.remove(dialogId)?.close()
                    true
                }

                SpiderProtocol.MSG_REPLY -> {
                    val data = message.data ?: return@Handler false
                    if (data.getString(SpiderProtocol.KEY_ID) != id) return@Handler false
                    unbind()
                    closeDialogs()
                    if (data.getBoolean(SpiderProtocol.KEY_OK, false)) {
                        finish(Result.success(data.getString(SpiderProtocol.KEY_DATA).orEmpty()))
                    } else {
                        val error = data.getString(SpiderProtocol.KEY_ERROR).orEmpty()
                        finish(Result.failure(IllegalStateException(error.ifBlank { "Spider 调用失败" })))
                    }
                    true
                }

                else -> false
            }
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
                armTimeout()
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
            timeoutHandler.removeCallbacksAndMessages(null)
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

    companion object {
        const val TAG = "BlinkSpiderClient"
        const val TIMEOUT_MS = 25_000L
        const val UTILITY_TIMEOUT_MS = 8_000L
        const val MAX_ATTEMPTS = 2
        const val WATCHDOG_MARGIN_MS = 1_000L
        const val MIN_DEADLINE_MS = 3_000L

        /** 主进程 UI 注册的对话框实现；为空时 JAR 的 dialog 会立即以空结果关闭。 */
        @JvmStatic
        @Volatile
        var dialogListener: DialogListener? = null
    }
}
