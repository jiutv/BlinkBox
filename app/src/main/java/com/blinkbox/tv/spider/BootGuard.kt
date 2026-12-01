package com.blinkbox.tv.spider

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * 运行在 :spider 进程内的 JAR 安全门。
 *
 * 核心机制：
 *   - disabled: Set<String> — 存已被禁用 JAR 的 sha256（sha 为空时降级用 jar 路径）
 *   - Looper tick 监测 — 每秒向 main looper post 一个 tick Runnable；如果 tick 执行时间
 *     与 post 时间差超过 WATCH_MS，说明 Spider 把 main looper 卡死 → mark disabled
 *   - InitWatch — Init.init(Context) 超过 INIT_WINDOW_MS 也标记 disabled
 *   - STABLE_RESET_MS 后清空 disabled，给 JAR 第二次机会
 *
 * 主进程也可以通过 [markDisabledFromClient] 把从客户端报的 disabled 状态同步到这里。
 * 但实际上 disabled 只在 :spider 进程里有意义（谁知道 JAR 谁来禁）。
 */
object BootGuard {

    private const val TAG = "BlinkBootGuard"

    /** Looper 卡顿阈值：tick 应在 250ms 内执行完，超过就当卡顿。 */
    private const val WATCH_MS = 1_500L

    /** Init 卡顿窗口：Init.init(Context) 超过 800ms 就说明 JAR 有问题。 */
    private const val INIT_WINDOW_MS = 800L

    /** 启动后多久清空一次 disabled 集合，给 JAR 第二次机会。 */
    private const val STABLE_RESET_MS = 30_000L

    /** Looper tick 周期。 */
    private const val TICK_PERIOD_MS = 1_000L

    @Volatile
    private var watchdogActive = false

    private val disabled = LinkedHashSet<String>()
    private val looperHandler by lazy { Handler(Looper.getMainLooper()) }

    private val currentSha = LinkedHashMap<String, Long>() // sha -> 进入时间
    private val currentInit = LinkedHashMap<String, Long>() // sha -> init 进入时间

    /** 启动 watchdog + 稳定重置。 */
    fun start() {
        if (watchdogActive) return
        watchdogActive = true
        looperHandler.postDelayed(tick, TICK_PERIOD_MS)
        looperHandler.postDelayed(resetDisabled, STABLE_RESET_MS)
    }

    /** 停止 watchdog。 */
    fun stop() {
        watchdogActive = false
        looperHandler.removeCallbacksAndMessages(null)
    }

    /** 调用 Spider 前标记当前 sha；调用后移除。 */
    fun beforeCall(sha: String) {
        val key = sha.normalized()
        synchronized(currentSha) { currentSha[key] = SystemClock.elapsedRealtime() }
    }

    fun afterCall(sha: String) {
        val key = sha.normalized()
        synchronized(currentSha) { currentSha.remove(key) }
    }

    /** Init 阶段单独打点，> INIT_WINDOW_MS 也会触发禁用。 */
    fun beginInit(sha: String) {
        val key = sha.normalized()
        synchronized(currentInit) { currentInit[key] = SystemClock.elapsedRealtime() }
    }

    fun endInit(sha: String) {
        val key = sha.normalized()
        val start = synchronized(currentInit) { currentInit.remove(key) } ?: return
        val elapsed = SystemClock.elapsedRealtime() - start
        if (elapsed > INIT_WINDOW_MS) {
            markDisabledInternal(key, "Init 耗时 ${elapsed}ms 超过 ${INIT_WINDOW_MS}ms 阈值")
        }
    }

    fun isDisabled(sha: String): Boolean = synchronized(disabled) {
        sha.normalized() in disabled
    }

    fun disabledReasons(): Map<String, String> = synchronized(disabled) {
        LinkedHashMap<String, String>(disabled)
    }

    /** 被外部（例如 watchdog 卡死）标记禁用。 */
    private fun markDisabledInternal(sha: String, reason: String) {
        val key = sha.normalized()
        synchronized(disabled) { disabled += key }
        Log.w(TAG, "JAR 已禁用 sha=${key.take(8)} 原因=$reason")
    }

    /** 主进程也能标记，但一般只在 :spider 里调用。 */
    fun markDisabled(sha: String, reason: String) = markDisabledInternal(sha, reason)

    private fun String.normalized(): String = trim()

    /** tick 每次被执行时，和 post 的时间差就是 Looper 空闲程度。 */
    private val tick = object : Runnable {
        override fun run() {
            if (!watchdogActive) return
            // 所有 currentSha 都还在说明 Spider 调用还没结束；
            // 如果距离上次 afterCall 已经很久但 Looper 还卡，
            // 说明 Spider 把 Looper 占死了 —— 看 currentSha 里谁在跑。
            val stuck = synchronized(currentSha) { currentSha.entries.firstOrNull() }
            if (stuck != null) {
                val elapsed = SystemClock.elapsedRealtime() - stuck.value
                if (elapsed > WATCH_MS) {
                    markDisabledInternal(stuck.key, "Looper 卡顿 ${elapsed}ms")
                    // 清除，让它别在同一个 tick 上反复触发
                    synchronized(currentSha) { currentSha.remove(stuck.key) }
                }
            }
            looperHandler.postDelayed(this, TICK_PERIOD_MS)
        }
    }

    /** 稳定重置 — 30s 后给所有 JAR 第二次机会。 */
    private val resetDisabled = Runnable {
        synchronized(disabled) {
            if (disabled.isNotEmpty()) {
                Log.i(TAG, "稳定窗口结束，清空 ${disabled.size} 个 disabled JAR")
                disabled.clear()
            }
        }
    }
}
