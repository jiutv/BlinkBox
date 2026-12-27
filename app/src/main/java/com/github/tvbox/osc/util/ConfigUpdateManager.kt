package com.github.tvbox.osc.util

import android.os.Handler
import android.os.Looper
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.orhanobut.hawk.Hawk
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 配置订阅自动更新：定时拉取已保存的配置地址，对比内容哈希与站点列表；
 * 发现新增 / 变更时给出「有新源」提示，用户确认后写入缓存并重载。
 */
object ConfigUpdateManager {

    private const val KEY_BASELINE = "config_update_baseline_v1"
    private const val KEY_PENDING = "config_update_pending_v1"
    private const val KEY_LAST_CHECK = "config_update_last_check_v1"
    private const val MAX_CHECK_URLS = 24

    data class Baseline(
        val hash: String = "",
        val keys: List<String> = emptyList(),
        val names: List<String> = emptyList(),
        val checkedAt: Long = 0L
    )

    data class PendingUpdate(
        val apiUrl: String = "",
        val newHash: String = "",
        val newKeys: List<String> = emptyList(),
        val newNames: List<String> = emptyList(),
        val addedNames: List<String> = emptyList(),
        val removedNames: List<String> = emptyList(),
        val totalSites: Int = 0,
        val format: String = "",
        val detectedAt: Long = 0L,
        val notified: Boolean = false
    ) {
        val addedCount: Int get() = addedNames.size
        val removedCount: Int get() = removedNames.size

        fun describe(): String {
            return when {
                addedCount > 0 && removedCount > 0 -> "新增 $addedCount 个源，移除 $removedCount 个源"
                addedCount > 0 -> "新增 $addedCount 个源"
                removedCount > 0 -> "移除 $removedCount 个源"
                else -> "配置内容已更新"
            }
        }
    }

    private val gson = Gson()
    private val baselineType = object : TypeToken<Map<String, Baseline>>() {}.type
    private val pendingType = object : TypeToken<Map<String, PendingUpdate>>() {}.type
    private val mainHandler = Handler(Looper.getMainLooper())
    private val checking = AtomicBoolean(false)
    private var lastAttemptAt = 0L

    // ===== 设置 =====

    fun autoUpdateHours(): Int = HawkConfig.configAutoUpdateHours()

    fun setAutoUpdateHours(hours: Int) {
        Hawk.put(HawkConfig.CONFIG_AUTO_UPDATE_HOURS, hours.coerceIn(0, 48))
    }

    // ===== 存储 =====

    @Synchronized
    private fun loadBaseline(): MutableMap<String, Baseline> {
        val raw: String = Hawk.get(KEY_BASELINE, "")
        if (raw.isEmpty()) return HashMap()
        return try {
            val map: Map<String, Baseline>? = gson.fromJson(raw, baselineType)
            if (map == null) HashMap() else HashMap(map)
        } catch (_: Throwable) {
            HashMap()
        }
    }

    @Synchronized
    private fun saveBaseline(map: Map<String, Baseline>) {
        try {
            Hawk.put(KEY_BASELINE, gson.toJson(map))
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    private fun loadPending(): MutableMap<String, PendingUpdate> {
        val raw: String = Hawk.get(KEY_PENDING, "")
        if (raw.isEmpty()) return HashMap()
        return try {
            val map: Map<String, PendingUpdate>? = gson.fromJson(raw, pendingType)
            if (map == null) HashMap() else HashMap(map)
        } catch (_: Throwable) {
            HashMap()
        }
    }

    @Synchronized
    private fun savePending(map: Map<String, PendingUpdate>) {
        try {
            Hawk.put(KEY_PENDING, gson.toJson(map))
        } catch (_: Throwable) {
        }
    }

    // ===== 查询 =====

    fun allUrls(): List<String> {
        val result = LinkedHashSet<String>()
        val current: String = Hawk.get(HawkConfig.API_URL, "")
        if (current.isNotBlank()) result.add(current.trim())
        val liveCurrent: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (liveCurrent.isNotBlank()) result.add(liveCurrent.trim())
        val vodHistory: ArrayList<String> = Hawk.get(HawkConfig.API_HISTORY, ArrayList<String>())
        vodHistory.forEach { if (it.isNotBlank()) result.add(it.trim()) }
        val liveHistory: ArrayList<String> = Hawk.get(HawkConfig.LIVE_API_HISTORY, ArrayList<String>())
        liveHistory.forEach { if (it.isNotBlank()) result.add(it.trim()) }
        return result.take(MAX_CHECK_URLS)
    }

    fun pendingAll(): List<PendingUpdate> = loadPending().values.sortedByDescending { it.detectedAt }

    fun pendingFor(apiUrl: String): PendingUpdate? = loadPending()[apiUrl]

    fun hasPending(apiUrl: String): Boolean = pendingFor(apiUrl) != null

    /** 忽略本次更新：把基线推进到最新内容，避免重复提示 */
    fun ignorePending(apiUrl: String) {
        val pending = loadPending()
        val item = pending.remove(apiUrl) ?: return
        val baseline = loadBaseline()
        baseline[apiUrl] = Baseline(
            hash = item.newHash,
            keys = item.newKeys,
            names = item.newNames,
            checkedAt = System.currentTimeMillis()
        )
        saveBaseline(baseline)
        savePending(pending)
    }

    // ===== 自动检查 =====

    /**
     * 到期时在后台检查配置更新；发现未通知过的新更新时回调（主线程）并标记已通知。
     */
    fun autoCheckIfDue(onNewPending: ((List<PendingUpdate>) -> Unit)? = null) {
        val hours = autoUpdateHours()
        if (hours <= 0) return
        val last: Long = Hawk.get(KEY_LAST_CHECK, 0L)
        val now = System.currentTimeMillis()
        if (last > 0 && now - last < hours * 3600_000L) return
        if (now - lastAttemptAt < 60_000L) return
        lastAttemptAt = now
        if (!checking.compareAndSet(false, true)) return
        Thread {
            try {
                checkAllSync()
                Hawk.put(KEY_LAST_CHECK, System.currentTimeMillis())
            } catch (_: Throwable) {
            } finally {
                val unnotified = ArrayList<PendingUpdate>()
                val pending = loadPending()
                var dirty = false
                for ((key, value) in pending.toList()) {
                    if (!value.notified) {
                        val marked = value.copy(notified = true)
                        pending[key] = marked
                        unnotified.add(marked)
                        dirty = true
                    }
                }
                if (dirty) savePending(pending)
                checking.set(false)
                if (unnotified.isNotEmpty()) {
                    mainHandler.post { onNewPending?.invoke(unnotified) }
                }
            }
        }.apply { isDaemon = true }.start()
    }

    /** 立即检查全部已保存配置（手动触发） */
    fun checkNow(onDone: ((List<PendingUpdate>) -> Unit)? = null) {
        if (!checking.compareAndSet(false, true)) {
            if (onDone != null) mainHandler.post { onDone(pendingAll()) }
            return
        }
        Thread {
            try {
                checkAllSync()
                Hawk.put(KEY_LAST_CHECK, System.currentTimeMillis())
            } catch (_: Throwable) {
            } finally {
                checking.set(false)
                val result = pendingAll()
                if (onDone != null) mainHandler.post { onDone(result) }
            }
        }.apply { isDaemon = true }.start()
    }

    /**
     * 启动时只比对当前使用的源（单个请求）：内容有变化就写入缓存并回调。
     * 这样改完远端配置 / JAR 后，下次启动就能生效，不用等订阅间隔。
     */
    fun checkActiveOnLaunch(onApplied: (() -> Unit)? = null) {
        if (autoUpdateHours() <= 0) return
        val apiUrl: String = Hawk.get(HawkConfig.API_URL, "")
        if (apiUrl.isBlank() || !apiUrl.startsWith("http")) return
        lastAttemptAt = System.currentTimeMillis()
        if (!checking.compareAndSet(false, true)) return
        Thread {
            try {
                val fetch = ConfigHealthChecker.fetchConfig(apiUrl)
                if (fetch.error.isNotEmpty() || fetch.content.isEmpty()) return@Thread
                val hash = MD5.encode(fetch.content)
                val cache = File(App.getInstance().filesDir.absolutePath + "/" + MD5.encode(apiUrl))
                val cached = try {
                    if (cache.exists()) cache.readText() else ""
                } catch (_: Throwable) {
                    ""
                }
                val applied = cached != fetch.content
                if (applied) {
                    FileUtils.saveCache(cache, fetch.content)
                    // 配置内容已变：清掉首页 / 列表缓存，重启首页时按新配置重新拉取
                    SourceViewModel.clearRuntimeCache()
                    val pendingMap = loadPending()
                    pendingMap.remove(apiUrl)
                    savePending(pendingMap)
                    ConfigHealthStore.clear(apiUrl)
                } else {
                    // 缓存已是最新，顺手清掉历史遗留的待更新标记
                    val pendingMap = loadPending()
                    if (pendingMap[apiUrl]?.newHash == hash) {
                        pendingMap.remove(apiUrl)
                        savePending(pendingMap)
                    }
                }
                val baseline = loadBaseline()
                baseline[apiUrl] = Baseline(hash, fetch.siteKeys, fetch.siteNames, System.currentTimeMillis())
                saveBaseline(baseline)
                Hawk.put(KEY_LAST_CHECK, System.currentTimeMillis())
                if (applied) mainHandler.post { onApplied?.invoke() }
            } catch (_: Throwable) {
            } finally {
                checking.set(false)
            }
        }.apply { isDaemon = true }.start()
    }

    private fun checkAllSync() {
        val urls = allUrls()
        if (urls.isEmpty()) return
        val baseline = loadBaseline()
        val pending = loadPending()
        var baselineDirty = false
        var pendingDirty = false
        val lock = Any()
        val pool = Executors.newFixedThreadPool(3)
        val futures = ArrayList<java.util.concurrent.Future<Unit>>()
        for (url in urls) {
            futures.add(pool.submit(Callable<Unit> {
                val fetch = ConfigHealthChecker.fetchConfig(url)
                if (fetch.error.isNotEmpty() || fetch.content.isEmpty()) return@Callable
                val hash = MD5.encode(fetch.content)
                synchronized(lock) {
                    val old = baseline[url]
                    if (old == null || old.hash.isEmpty()) {
                        // 首次检查：记录基线，不提示更新
                        baseline[url] = Baseline(hash, fetch.siteKeys, fetch.siteNames, System.currentTimeMillis())
                        baselineDirty = true
                    } else if (old.hash != hash) {
                        val oldKeys = old.keys.toSet()
                        val newKeys = fetch.siteKeys.toSet()
                        val nameByKey = HashMap<String, String>()
                        fetch.siteKeys.forEachIndexed { index, key ->
                            nameByKey[key] = fetch.siteNames.getOrNull(index) ?: key
                        }
                        old.keys.forEachIndexed { index, key ->
                            if (!nameByKey.containsKey(key)) {
                                nameByKey[key] = old.names.getOrNull(index) ?: key
                            }
                        }
                        val addedNames = fetch.siteKeys.filter { it !in oldKeys }.map { nameByKey[it] ?: it }
                        val removedNames = old.keys.filter { it !in newKeys }.map { nameByKey[it] ?: it }
                        val existing = pending[url]
                        val notified = existing != null && existing.newHash == hash && existing.notified
                        pending[url] = PendingUpdate(
                            apiUrl = url,
                            newHash = hash,
                            newKeys = fetch.siteKeys,
                            newNames = fetch.siteNames,
                            addedNames = addedNames,
                            removedNames = removedNames,
                            totalSites = fetch.siteKeys.size,
                            format = fetch.format,
                            detectedAt = System.currentTimeMillis(),
                            notified = notified
                        )
                        pendingDirty = true
                    } else {
                        val existing = pending[url]
                        // 远端已回滚到旧内容时清理过期提示
                        if (existing != null && existing.newHash != hash) {
                            pending.remove(url)
                            pendingDirty = true
                        }
                    }
                }
            }))
        }
        for (future in futures) {
            try {
                future.get()
            } catch (_: Throwable) {
            }
        }
        pool.shutdownNow()
        synchronized(this) {
            if (baselineDirty) saveBaseline(baseline)
            if (pendingDirty) savePending(pending)
        }
    }

    // ===== 应用更新 =====

    fun applyUpdate(apiUrl: String, callback: (Boolean, String) -> Unit) {
        Thread {
            val pending = pendingFor(apiUrl)
            if (pending == null) {
                mainHandler.post { callback(false, "没有待更新的配置") }
                return@Thread
            }
            val fetch = ConfigHealthChecker.fetchConfig(apiUrl)
            if (fetch.error.isNotEmpty() || fetch.content.isEmpty()) {
                mainHandler.post { callback(false, "更新失败: ${fetch.error.ifEmpty { "内容为空" }}") }
                return@Thread
            }
            try {
                val cache = File(App.getInstance().filesDir.absolutePath + "/" + MD5.encode(apiUrl))
                FileUtils.saveCache(cache, fetch.content)
                val hash = MD5.encode(fetch.content)
                val baseline = loadBaseline()
                baseline[apiUrl] = Baseline(hash, fetch.siteKeys, fetch.siteNames, System.currentTimeMillis())
                saveBaseline(baseline)
                val pendingMap = loadPending()
                pendingMap.remove(apiUrl)
                savePending(pendingMap)
                ConfigHealthStore.clear(apiUrl)
                // 配置已换新：清掉首页 / 列表的本地缓存，避免新配置下还显示旧站点内容
                SourceViewModel.clearRuntimeCache()
                mainHandler.post { callback(true, "已更新：${pending.describe()}") }
            } catch (th: Throwable) {
                mainHandler.post { callback(false, "更新写入失败: ${th.message ?: th.javaClass.simpleName}") }
            }
        }.apply { isDaemon = true }.start()
    }
}
