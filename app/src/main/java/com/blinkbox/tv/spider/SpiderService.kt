package com.blinkbox.tv.spider

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import com.github.catvod.crawler.JsLoader
import com.github.catvod.crawler.Spider
import com.github.catvod.crawler.SpiderApi
import com.github.catvod.crawler.SpiderNull
import com.github.catvod.crawler.js.JsSpider
import com.blinkbox.tv.spider.server.ProxyServer
import com.blinkbox.tv.spider.server.RemoteServer
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import java.io.File
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * 运行在独立 :spider 进程的 JAR 宿主。
 *
 * 主进程只通过 Messenger 发送动作，所有类加载、初始化和调用都在这里完成。
 * 单次调用超时会主动结束本进程，主进程重绑后即可恢复。
 */
class SpiderService : Service() {

    // 按站点分流：不同站点可并行，同一站点仍串行，避免 JAR/JS 实例被并发调用
    private val siteExecutors = ConcurrentHashMap<String, ExecutorService>()
    // 每个 Spider 实例一把创建锁：首次加载互不阻塞
    private val instanceLocks = ConcurrentHashMap<String, Any>()
    // 连续失败熔断：某个 JAR 因 native/架构问题失败一次后永久跳过，不再尝试
    private val incompatibleJars = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val cancelled = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val gson = Gson()
    private val spiders = mutableMapOf<String, SpiderEntry>()
    private val loaders = object : LinkedHashMap<String, DexClassLoader>(4, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, DexClassLoader>?,
        ): Boolean = size > MAX_LOADERS
    }
    private val prepared: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val spiderApi = SpiderApi()
    private val jsLoader = JsLoader()
    private val watchdog = Handler(Looper.getMainLooper())

    private val looperHandler = Handler(Looper.getMainLooper()) { message ->
        when (message.what) {
            SpiderProtocol.MSG_CALL -> {
                handle(message)
                true
            }

            SpiderProtocol.MSG_CANCEL -> {
                message.data?.getString(SpiderProtocol.KEY_ID)?.let { cancelled.add(it) }
                true
            }

            else -> false
        }
    }
    private val messenger = Messenger(looperHandler)

    override fun onCreate() {
        super.onCreate()
        // 清理上次运行留下的 ReLinker / 第三方 JAR 解压的 native .so
        // —— 它们可能来自不同架构（如 aarch64 模拟器遗留到 x86_64），
        //    每次 System.load 都会触发 UnsatisfiedLinkError 并让整个 Spider 类初始化失败。
        runCatching { cleanStaleNativeArtifacts(cacheDir) }
        BootGuard.start()
        // JS 源的 getProxy()/js2Proxy() 需要本地 HTTP 服务；与 JAR/JS 同进程才能直接回传流
        ProxyServer.start(this, jsLoader)
    }

    override fun onBind(intent: Intent?): IBinder {
        BootGuard.start()
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        ProxyServer.stop()
        BootGuard.stop()
        val entries = synchronized(spiders) {
            spiders.values.toList().also { spiders.clear() }
        }
        entries.forEach { runCatching { it.spider.destroy() } }
        synchronized(loaders) { loaders.clear() }
        instanceLocks.clear()
        runCatching { JsLoader.destroy() }
        siteExecutors.values.forEach { runCatching { it.shutdownNow() } }
        siteExecutors.clear()
        cancelled.clear()
        super.onDestroy()
    }

    private fun handle(message: Message) {
        val data = message.data ?: return
        val replyTo = message.replyTo ?: return
        val id = data.getString(SpiderProtocol.KEY_ID).orEmpty()
        val deadline = data.getLong(SpiderProtocol.KEY_DEADLINE_MS)
            .takeIf { it > 0L } ?: DEFAULT_DEADLINE_MS
        val sha = data.getString(SpiderProtocol.KEY_SHA256).orEmpty()
        val action = data.getString(SpiderProtocol.KEY_ACTION).orEmpty()
        val api = data.getString(SpiderProtocol.KEY_API).orEmpty()
        val extend = data.getString(SpiderProtocol.KEY_EXTEND).orEmpty()
        val jar = data.getString(SpiderProtocol.KEY_JAR).orEmpty()
        // 工具类调用（如存 m3u8 槽位）不加载 JAR/JS，也不该触发进程级看门狗
        val utility = action == SpiderProtocol.ACTION_PUT_M3U8

        // 站点级队列：同站点串行，不同站点并行，慢源不再堵住其他站点
        val queueKey = data.getString(SpiderProtocol.KEY_SITE_KEY).orEmpty()
            .ifBlank { "$sha|$api|$extend" }
            .ifBlank { jar.ifBlank { "default" } }
        val executor = siteExecutors.getOrPut(queueKey) { newLaneExecutor(queueKey) }

        executor.execute {
            // 客户端已超时/取消：排队中的调用直接丢弃，不再占用执行时间
            if (cancelled.remove(id)) return@execute

            // 看门狗从真正开始执行时计时，排队时间不算超时
            val watchdogTask = Runnable {
                Log.e(TAG, "Spider 调用超过 ${deadline}ms，结束 :spider 进程")
                if (sha.isNotBlank()) BootGuard.markDisabled(sha, "Watchdog ${deadline}ms 超时")
                Process.killProcess(Process.myPid())
            }
            if (!utility) {
                watchdog.postDelayed(
                    watchdogTask,
                    deadline.coerceIn(MIN_DEADLINE_MS, MAX_DEADLINE_MS),
                )
            }
            try {
                val result = runCatching { execute(data, sha) }
                val reply = Bundle().apply {
                    putString(SpiderProtocol.KEY_ID, id)
                    putBoolean(SpiderProtocol.KEY_OK, result.isSuccess)
                    putString(SpiderProtocol.KEY_DATA, result.getOrNull().orEmpty())
                    putString(SpiderProtocol.KEY_ERROR, result.exceptionOrNull()?.readable().orEmpty())
                }
                runCatching {
                    replyTo.send(Message.obtain(null, SpiderProtocol.MSG_REPLY).apply { this.data = reply })
                }.onFailure { Log.w(TAG, "回复失败：${it.readable()}") }
            } finally {
                watchdog.removeCallbacks(watchdogTask)
                cancelled.remove(id)
            }
        }
    }

    /**
     * 站点专用车道：单线程保证同站点串行；空闲 [LANE_KEEP_ALIVE_SECONDS] 秒后线程自动回收，
     * 避免几十个站点各留一个常驻线程。
     */
    private fun newLaneExecutor(queueKey: String): ExecutorService =
        ThreadPoolExecutor(
            0,
            1,
            LANE_KEEP_ALIVE_SECONDS,
            TimeUnit.SECONDS,
            LinkedBlockingQueue<Runnable>(),
        ) { runnable ->
            Thread(runnable, "spider-${queueKey.take(24)}").apply { isDaemon = true }
        }

    private fun execute(data: Bundle, sha: String): String {
        val action = data.getString(SpiderProtocol.KEY_ACTION).orEmpty()
        if (action == SpiderProtocol.ACTION_PING) return "pong"
        if (action == SpiderProtocol.ACTION_PUT_M3U8) {
            return RemoteServer.putM3u8Content(
                data.getString(SpiderProtocol.KEY_M3U8_CONTENT).orEmpty(),
            )
        }

        val protocol = data.getInt(SpiderProtocol.KEY_PROTOCOL)
        if (protocol != 0 && protocol != SpiderProtocol.PROTOCOL_VERSION) {
            throw IllegalStateException("Spider 协议版本不匹配：$protocol")
        }

        val jarPath = data.getString(SpiderProtocol.KEY_JAR).orEmpty()
        val api = data.getString(SpiderProtocol.KEY_API).orEmpty()
        val extend = data.getString(SpiderProtocol.KEY_EXTEND).orEmpty()

        // JS 源：api 指向 .js，不需要 JAR，也不需要 BootGuard 的 JAR 禁用状态
        if (isJsApi(api)) {
            val jsJar = data.getString(SpiderProtocol.KEY_JAR).orEmpty()
            val siteKey = data.getString(SpiderProtocol.KEY_SITE_KEY).orEmpty()
                .ifBlank { "js|$api|$extend" }
            val spider = jsLoader.getSpider(siteKey, api, extend, jsJar)
            if (spider is SpiderNull) {
                throw IllegalStateException(
                    "JS 源加载失败：${jsLoader.lastError ?: api.takeLast(80)}",
                )
            }
            val result = dispatch(spider, action, data)
            if (result.isBlank()) {
                val js = spider as? JsSpider
                val detail = js?.runtimeError
                if (!detail.isNullOrBlank()) {
                    val tail = js.consoleTail()
                    val suffix = if (tail.isNotBlank()) "｜脚本日志：$tail" else ""
                    throw IllegalStateException("JS $action 无结果：$detail$suffix")
                }
            }
            return result
        }

        if (BootGuard.isDisabled(sha)) {
            throw IllegalStateException(
                "${SpiderProtocol.ERR_DISABLED_PREFIX} JAR 已被禁用（sha=${sha.take(8)}），跳过本次调用"
            )
        }
        val jarFingerprint = sha.ifBlank { jarPath }
        if (incompatibleJars.contains(jarFingerprint)) {
            throw IllegalStateException(
                "JAR 架构不兼容（进程内已熔断），跳过本次调用：${jarPath.substringAfterLast('/')}"
            )
        }
        if (jarPath.isBlank()) throw IllegalStateException("缺少 JAR 地址")
        val file = File(jarPath)
        if (!file.exists() || file.length() <= 0L) {
            throw IllegalStateException("JAR 不存在：${file.name}")
        }

        // loadSpider 不在 BootGuard 监测内 — 大 JAR 首次加载（DexClassLoader + DexFile 枚举）2~3s 是正常的
        // 按实例 key 加创建锁：不同 JAR/站点的首次加载可以并行，不再串行在全局锁上
        val spider = obtainSpider(file, sha, api, extend)

        // BootGuard 只包真正的 Spider API 调用
        BootGuard.beforeCall(sha)
        try {
            return dispatch(spider, action, data)
        } finally {
            BootGuard.afterCall(sha)
        }
    }

    private fun dispatch(spider: Spider, action: String, data: Bundle): String = when (action) {
        SpiderProtocol.ACTION_HOME -> spider.homeContent(data.getBoolean(SpiderProtocol.KEY_FILTER))
        SpiderProtocol.ACTION_HOME_VOD -> spider.homeVideoContent()
        SpiderProtocol.ACTION_CATEGORY -> {
            val extendMap = parseMap(data.getString(SpiderProtocol.KEY_EXTEND_MAP))
            spider.categoryContent(
                data.getString(SpiderProtocol.KEY_TID),
                data.getString(SpiderProtocol.KEY_PAGE).orEmpty(),
                data.getBoolean(SpiderProtocol.KEY_FILTER),
                extendMap,
            )
        }

        SpiderProtocol.ACTION_DETAIL -> {
            val ids = parseList(data.getString(SpiderProtocol.KEY_IDS))
            spider.detailContent(ids)
        }

        SpiderProtocol.ACTION_SEARCH -> spider.searchContent(
            data.getString(SpiderProtocol.KEY_KEYWORD),
            data.getBoolean(SpiderProtocol.KEY_QUICK),
        )

        SpiderProtocol.ACTION_PLAYER -> spider.playerContent(
            data.getString(SpiderProtocol.KEY_FLAG),
            data.getString(SpiderProtocol.KEY_URL).orEmpty(),
            parseList(data.getString(SpiderProtocol.KEY_VIP_FLAGS)),
        )

        SpiderProtocol.ACTION_LIVE -> spider.liveContent(data.getString(SpiderProtocol.KEY_URL))

        else -> throw IllegalArgumentException("未知动作：$action")
    }.orEmpty()

    private fun isJsApi(api: String): Boolean {
        val normalized = api.trim().lowercase()
        return normalized.endsWith(".js") ||
            normalized.contains(".js?") ||
            normalized.contains(".js;")
    }

    /** 取（必要时创建）Spider 实例；创建按实例 key 加锁，互不阻塞其他站点。 */
    private fun obtainSpider(file: File, sha: String, api: String, extend: String): Spider {
        val key = "${sha.ifBlank { file.absolutePath }}|$api|$extend"
        synchronized(spiders) { spiders[key]?.let { return it.spider } }
        val lock = instanceLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            synchronized(spiders) { spiders[key]?.let { return it.spider } }
            val entry = loadSpider(file, sha, api, extend)
            synchronized(spiders) { spiders[key] = entry }
            return entry.spider
        }
    }

    private fun loadSpider(jar: File, sha: String, api: String, extend: String): SpiderEntry {
        val key = sha.ifBlank { jar.absolutePath }
        if (jar.canWrite()) {
            runCatching { jar.setReadOnly() }
        }
        // ── loadSpider 前再清一次残留 —— onCreate 可能因进程常驻没跑，这里每次都跑 ──
        runCatching { cleanStaleNativeArtifacts(cacheDir) }

        // ── 硬校验：JAR 必须是有效的 ZIP/DEX ──
        // 某些被污染的配置把 jar URL 指向 PNG/HTML（如 nos.netease.com/vcloud-statistic/...），
        // DexClassLoader 虽然能"加载"它们但找不到任何类，更糟的是 ReLinker 可能会尝试解压
        runCatching { ZipFile(jar).close() }.onFailure {
            val msg = "JAR 不是有效的 ZIP/Dex 文件（可能 URL 被污染成了图片/HTML），拒绝加载：${jar.name} size=${jar.length()}"
            Log.w(TAG, msg)
            markIncompatible(sha)
            throw IllegalStateException(msg)
        }

        val loader = synchronized(loaders) {
            loaders[key] ?: DexClassLoader(
                jar.absolutePath,
                codeCacheDir.absolutePath,
                null,
                javaClass.classLoader,
            ).also { loaders[key] = it }
        }

        // ── 架构预检：在任何类加载之前检查 JAR 内嵌 native .so 是否兼容当前设备 ──
        // 第三方 CatVod JAR 常内嵌 ReLinker，会在首次类初始化时把 .so 解压到 cacheDir
        // 再 System.load。如果 JAR 只有 arm64-v8a 而设备是 x86_64，dlopen 必炸，
        // 且会让整个 Spider 类（及其父类的静态初始化）全部失败。
        // 这里读 JAR 的 ZIP 目录（零副作用），不触发任何 native 解压。
        val nativeResult = jarNativeAbiCompatibility(jar)
        when (nativeResult) {
            is NativeAbiResult.Incompatible -> {
                val msg = "JAR 内嵌 native .so 与设备架构不兼容：${nativeResult.reason}，跳过加载：${jar.name}"
                Log.w(TAG, msg)
                markIncompatible(sha)
                throw IllegalStateException(msg)
            }
            is NativeAbiResult.ReadError -> {
                // ZIP 能打开但条目读失败（加密包？损坏？），保守放行
                Log.w(TAG, "JAR ZIP 条目读异常，保守放行：${nativeResult.message}")
            }
            NativeAbiResult.Compatible, NativeAbiResult.NoNative -> { /* OK */ }
        }

        prepare(loader, key, jar, sha)

        val classes = findSpiderClasses(jar, api, loader)
        if (classes.isEmpty()) {
            val msg = "JAR 中没有找到 Spider 子类（可能是损坏的 JAR 或非 Spider 格式）"
            Log.w(TAG, msg)
            throw IllegalStateException(msg)
        }

        val simple = api.removePrefix("csp_").substringAfterLast('.')
        val target = classes.firstOrNull { it.simpleName.equals(simple, true) }
            ?: classes.firstOrNull { simple.isNotBlank() && it.simpleName.contains(simple, true) }
            ?: classes.first()
        // ── newInstance 会触发目标类的静态初始化块，可能因 native so 不兼容而炸 ──
        val instance = try {
            target.getDeclaredConstructor().newInstance()
        } catch (linkage: LinkageError) {
            val chain = linkage.readable()
            Log.w(TAG, "JAR 类初始化失败（native 不兼容或类缺失）：$chain")
            markIncompatible(sha)
            throw IllegalStateException("JAR 类初始化失败：${chain.take(300)}")
        }
        val spider = instance as Spider
        spider.init(this, extend)
        runCatching { spider.initApi(spiderApi) }
            .onFailure { Log.w(TAG, "initApi 跳过：${it.readable()}") }
        return SpiderEntry(spider)
    }

    private fun markIncompatible(sha: String) {
        val fingerprint = sha.ifBlank { "" }
        if (fingerprint.isNotBlank()) {
            incompatibleJars.add(fingerprint)
            Log.i(TAG, "JAR 已标记架构不兼容：sha=${fingerprint.take(8)}，后续调用直接跳过")
        }
    }

    private fun prepare(loader: DexClassLoader, key: String, jar: File, sha: String) {
        if (!prepared.add(key)) return
        // Init 阶段可能有网络请求或死循环，用 BootGuard 打点
        BootGuard.beginInit(sha.ifBlank { jar.absolutePath })
        runCatching { invokeInit(loader) }
        BootGuard.endInit(sha.ifBlank { jar.absolutePath })
        invokeProxy(loader)
    }

    private fun invokeInit(loader: DexClassLoader) {
        // 兼容老设备 DexClassLoader 异步加载 — 第一次 loadClass 可能 ClassNotFound
        runCatching {
            var initOk = false
            repeat(INIT_RETRY_COUNT) { attempt ->
                try {
                    val clazz = Class.forName(INIT_CLASS, true, loader)
                    clazz.getMethod("init", Context::class.java).invoke(null, applicationContext)
                    initOk = true
                    Log.i(TAG, "Init.init 成功（attempt ${attempt + 1}）")
                    return@repeat
                } catch (e: ClassNotFoundException) {
                    Thread.sleep(INIT_RETRY_MS) // Dex 还在后台加载
                } catch (e: Throwable) {
                    Log.w(TAG, "Init attempt ${attempt + 1}: ${e.readable()}")
                    Thread.sleep(INIT_RETRY_MS)
                }
            }
            if (!initOk) Log.w(TAG, "Init.init 全部重试失败")
        }.onFailure { error ->
            Log.w(TAG, "Init 初始化跳过：${error.readable()}")
        }
    }

    private fun invokeProxy(loader: DexClassLoader) {
        runCatching {
            val clazz = Class.forName(PROXY_CLASS, true, loader)
            val params = HashMap<String, String>()
            val method = runCatching { clazz.getMethod("proxy", Map::class.java) }
                .getOrElse { clazz.getMethod("proxy", HashMap::class.java) }
            method.invoke(null, params)
        }.onFailure { error ->
            if (error !is ClassNotFoundException) {
                Log.w(TAG, "Proxy 初始化跳过：${error.readable()}")
            }
        }
    }

    private fun findSpiderClasses(jar: File, api: String, loader: DexClassLoader): List<Class<*>> {
        val found = linkedMapOf<String, Class<*>>()
        classHints(api).forEach { name ->
            runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { found[it.name] = it }
        }
        if (found.isEmpty()) {
            val optimized = File(codeCacheDir, "enum-${jar.name.hashCode()}.dex")
            if (optimized.exists()) optimized.delete()
            runCatching {
                val dex = DexFile.loadDex(jar.absolutePath, optimized.absolutePath, 0)
                try {
                    val entries = dex.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement()
                        runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { found[it.name] = it }
                    }
                } finally {
                    dex.close()
                }
            }.onFailure { Log.w(TAG, "枚举 JAR 失败：${it.readable()}") }
        }
        return found.values.filter { clazz ->
            Spider::class.java.isAssignableFrom(clazz) &&
                !clazz.isInterface &&
                !Modifier.isAbstract(clazz.modifiers) &&
                Modifier.isPublic(clazz.modifiers)
        }
    }

    private fun classHints(api: String): List<String> = buildList {
        val trimmed = api.trim()
        if (trimmed.contains('.')) add(trimmed)
        val simple = trimmed.removePrefix("csp_").substringAfterLast('.')
        if (simple.isNotBlank()) {
            add("com.github.catvod.spider.$simple")
            add(simple)
        }
    }

    private fun parseMap(raw: String?): HashMap<String, String> {
        if (raw.isNullOrBlank()) return HashMap()
        return runCatching {
            val type = object : TypeToken<HashMap<String, String>>() {}.type
            gson.fromJson<HashMap<String, String>>(raw, type) ?: HashMap()
        }.getOrDefault(HashMap())
    }

    private fun parseList(raw: String?): ArrayList<String> {
        if (raw.isNullOrBlank()) return ArrayList()
        return runCatching {
            val type = object : TypeToken<List<String>>() {}.type
            ArrayList(gson.fromJson<List<String>>(raw, type).orEmpty())
        }.getOrDefault(ArrayList())
    }

    private fun Throwable.readable(): String =
        generateSequence(this) { it.cause }
            .take(4)
            .joinToString(" <- ") { error ->
                error.javaClass.simpleName + (error.message?.let { ": $it" } ?: "")
            }
            .take(1200)

    // ─── Native 架构兼容预检 & 残留清理 ──────────────────────────────

    /** JAR native ABI 预检结果。 */
    private sealed class NativeAbiResult {
        data object Compatible : NativeAbiResult()
        data object NoNative : NativeAbiResult()
        data class Incompatible(val reason: String) : NativeAbiResult()
        data class ReadError(val message: String) : NativeAbiResult()
    }

    /**
     * 读 JAR ZIP 目录（零副作用，不触发任何类加载或 native 解压），
     * 判断 JAR 内嵌的 native .so 与当前设备架构是否兼容。
     *
     * 扫描**所有** `.so` 条目（不管是否在 lib/<abi>/ 下），兼容 ReLinker 的各种打包方式。
     */
    private fun jarNativeAbiCompatibility(jar: File): NativeAbiResult {
        val targetAbis = targetAbis().toSet()
        return runCatching {
            ZipFile(jar).use { zip ->
                val entries = zip.entries().toList()
                // 扫描所有以 .so 结尾的条目，从路径中提取 ABI
                val soAbis = mutableSetOf<String>()
                for (entry in entries) {
                    val name = entry.name
                    if (!name.endsWith(".so", ignoreCase = true)) continue
                    // 从常见路径提取 ABI：lib/<abi>/xxx.so, assets/lib/<abi>/xxx.so, jni/<abi>/xxx.so
                    // 也兼容 Relinker 自定义打包路径中的 abis/<abi>/ 段
                    val path = name.replace('\\', '/')
                    val parts = path.split('/')
                    // 检查路径中任何段是否是有效 ABI 名称
                    for (part in parts) {
                        if (part in ALL_KNOWN_ABIS) {
                            soAbis.add(part)
                            break
                        }
                    }
                }
                if (soAbis.isEmpty()) return@use NativeAbiResult.NoNative
                if (soAbis.any { it in targetAbis }) {
                    NativeAbiResult.Compatible
                } else {
                    NativeAbiResult.Incompatible(
                        "JAR 内嵌 so 架构=$soAbis，设备需要=$targetAbis"
                    )
                }
            }
        }.fold(
            onSuccess = { it },
            onFailure = { NativeAbiResult.ReadError(it.message ?: "unknown") },
        )
    }

    /** 所有可能在 Android JAR 里出现的 ABI 名称。 */
    private val ALL_KNOWN_ABIS = setOf(
        "arm64-v8a", "armeabi-v7a", "armeabi",
        "x86_64", "x86",
        "mips64", "mips",
    )

    /** 当前设备支持的所有 ABI（64 位优先，Android 兼容时会 fallback 到 32 位）。 */
    private fun targetAbis(): List<String> = buildList {
        addAll(Build.SUPPORTED_64_BIT_ABIS)
        addAll(Build.SUPPORTED_32_BIT_ABIS)
    }

    /**
     * 清理 cacheDir 中 ReLinker / 第三方 JAR 解压的残留 native so。
     *
     * 这些文件通常是隐藏的（`.` 开头）、无扩展名、大小 4KB+，
     * 命名形态如 `.aowucig4vv72vmz`（hash 化）。它们属于上次运行时从 JAR 解压出的 .so，
     * 可能来自不兼容架构（如 aarch64 模拟器遗留到 x86_64），每次加载都会触发 dlopen 失败。
     * 我们自己管理的文件都在 filesDir/spider/ 下或 cacheDir/catvod_jsapi/ 下，不会被误删。
     */
    private fun cleanStaleNativeArtifacts(cacheDir: File) {
        val deleted = mutableListOf<String>()
        runCatching {
            cacheDir.listFiles()?.forEach { file ->
                if (file.isDirectory) return@forEach
                val name = file.name
                // 只处理隐藏文件（`.` 开头）且无常见后缀的
                if (!name.startsWith('.')) return@forEach
                if (name.endsWith(".jar") || name.endsWith(".dex") || name.endsWith(".tmp")) return@forEach
                if (file.length() < 4_096) return@forEach  // 太小的不是 so
                if (file.delete()) deleted.add(name)
            }
        }
        if (deleted.isNotEmpty()) {
            Log.i(TAG, "清理残留 native 文件 ${deleted.size} 个：${deleted.take(3).joinToString()}${if (deleted.size > 3) "…" else ""}")
        }
    }

    private data class SpiderEntry(val spider: Spider)

    private companion object {
        const val TAG = "BlinkSpider"
        const val MAX_LOADERS = 4
        const val INIT_CLASS = "com.github.catvod.spider.Init"
        const val PROXY_CLASS = "com.github.catvod.spider.Proxy"
        const val DEFAULT_DEADLINE_MS = 25_000L
        const val MIN_DEADLINE_MS = 3_000L
        const val MAX_DEADLINE_MS = 60_000L
        const val INIT_RETRY_COUNT = 5
        const val INIT_RETRY_MS = 200L
        const val LANE_KEEP_ALIVE_SECONDS = 30L
    }
}
