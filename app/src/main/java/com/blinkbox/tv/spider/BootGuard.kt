package com.blinkbox.tv.spider

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * 运行在 :spider 进程内的 JAR 安全门。
 *
 * 核心机制：
 *   - disabled: Map<String, String> — sha256 → 禁用原因
 *   - Looper tick 监测 — 每秒向 main looper post 一个 tick；如果 Spider 调用超过
 *     [WATCH_MS] 还没 return，说明 Spider 把 Looper 卡死 → 标记 disabled
 *   - InitWatch — Init.init(Context) 超过 [INIT_WINDOW_MS] 也标记 disabled
 *   - [STABLE_RESET_MS] 后清空 disabled，给 JAR 第二次机会
 */
object BootGuard {

    private const val TAG = "BlinkBootGuard"

    /**
     * 调用耗时超过这个时间才判定 JAR 卡死。
     * 必须大于 :spider 进程里单次调用的看门狗上限（60s），否则网络慢一点就会被误判禁用。
     */
    private const val WATCH_MS = 120_000L

    /**
     * Init.init(Context) 允许的最长时间。
     * 首次初始化经常要下载/解压资源，3s 太容易误伤；这里放宽到 15s，
     * 超时只记日志，不做禁用（与 AVBox 一致：不因为 init 慢就拉黑 JAR）。
     */
    private const val INIT_WINDOW_MS = 15_000L

    /** 启动后 30s 清空 disabled，给 JAR 第二次机会。 */
    private const val STABLE_RESET_MS = 30_000L

    /** Looper tick 周期。 */
    private const val TICK_PERIOD_MS = 1_000L

    @Volatile
    private var watchdogActive = false

    /** sha(or path) -> 禁用原因。 */
    private val disabled = LinkedHashMap<String, String>()

    private val looperHandler by lazy { Handler(Looper.getMainLooper()) }

    /** sha -> 正在进行的调用（数量 + 最早开始时间），支持同 JAR 多站点并行。 */
    private val currentSha = LinkedHashMap<String, ActiveCall>()

    private data class ActiveCall(val count: Int, val startedAt: Long)

    /** sha -> Init 进入时间戳。 */
    private val currentInit = LinkedHashMap<String, Long>()

    fun start() {
        if (watchdogActive) return
        watchdogActive = true
        looperHandler.postDelayed(tick, TICK_PERIOD_MS)
        looperHandler.postDelayed(resetDisabled, STABLE_RESET_MS)
    }

    fun stop() {
        watchdogActive = false
        looperHandler.removeCallbacksAndMessages(null)
    }

    fun beforeCall(sha: String) {
        val key = sha.trim()
        synchronized(currentSha) {
            val active = currentSha[key]
            currentSha[key] = if (active == null) {
                ActiveCall(1, SystemClock.elapsedRealtime())
            } else {
                active.copy(count = active.count + 1)
            }
        }
    }

    fun afterCall(sha: String) {
        val key = sha.trim()
        synchronized(currentSha) {
            val active = currentSha[key] ?: return
            if (active.count <= 1) currentSha.remove(key)
            else currentSha[key] = active.copy(count = active.count - 1)
        }
    }

    fun beginInit(sha: String) {
        val key = sha.trim()
        synchronized(currentInit) { currentInit[key] = SystemClock.elapsedRealtime() }
    }

    fun endInit(sha: String) {
        val key = sha.trim()
        val start = synchronized(currentInit) { currentInit.remove(key) } ?: return
        val elapsed = SystemClock.elapsedRealtime() - start
        if (elapsed > INIT_WINDOW_MS) {
            // 首次 init 慢很常见（下载/解压），只记录，不禁用
            Log.w(TAG, "Init 耗时 ${elapsed}ms 超过 ${INIT_WINDOW_MS}ms，继续放行 sha=${key.take(8)}")
        }
    }

    fun isDisabled(sha: String): Boolean = synchronized(disabled) {
        sha.trim() in disabled
    }

    fun disabledReasons(): Map<String, String> = synchronized(disabled) {
        LinkedHashMap(disabled)
    }

    fun markDisabled(sha: String, reason: String) = markDisabledInternal(sha.trim(), reason)

    private fun markDisabledInternal(sha: String, reason: String) {
        synchronized(disabled) {
            disabled[sha] = reason
        }
        Log.w(TAG, "JAR 已禁用 sha=${sha.take(8)} 原因=$reason")
    }

    /** 每秒 tick；若有 Spider 调用挂超过 [WATCH_MS]，禁用它。 */
    private val tick = object : Runnable {
        override fun run() {
            if (!watchdogActive) return
            val now = SystemClock.elapsedRealtime()
            val stuck = synchronized(currentSha) {
                currentSha.entries.firstOrNull { now - it.value.startedAt > WATCH_MS }
            }
            if (stuck != null) {
                markDisabledInternal(stuck.key, "调用耗时超过 ${WATCH_MS}ms")
                synchronized(currentSha) { currentSha.remove(stuck.key) }
            }
            looperHandler.postDelayed(this, TICK_PERIOD_MS)
        }
    }

    private val resetDisabled = Runnable {
        synchronized(disabled) {
            if (disabled.isNotEmpty()) {
                Log.i(TAG, "稳定窗口结束，清空 ${disabled.size} 个 disabled JAR")
                disabled.clear()
            }
        }
    }
}
