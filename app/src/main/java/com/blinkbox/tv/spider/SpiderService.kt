package com.blinkbox.tv.spider

import android.app.NotificationChannel
import android.app.NotificationManager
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
import androidx.core.app.NotificationCompat
import com.blinkbox.tv.R
import com.blinkbox.tv.data.DohResolver
import com.github.catvod.crawler.JsLoader
import com.github.catvod.crawler.Spider
import com.github.catvod.crawler.SpiderApi
import com.github.catvod.crawler.SpiderDebug
import com.github.catvod.crawler.SpiderNull
import com.github.catvod.crawler.js.JsSpider
import com.github.catvod.net.Net
import com.github.catvod.utils.Dialog
import com.github.catvod.utils.Local
import com.blinkbox.tv.spider.server.ProxyServer
import com.blinkbox.tv.spider.server.RemoteServer
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.LinkedHashMap
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.function.Function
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
    // 加载失败的 JAR 短暂冷却（不做永久熔断）：冷却结束后会自动重试
    private val loadFailures = ConcurrentHashMap<String, Long>()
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

    private data class PendingDialog(
        val replyTo: Messenger,
        val future: CompletableFuture<String?>,
        val callback: Function<JSONObject, CompletableFuture<String>>?,
    )

    private val pendingDialogs = ConcurrentHashMap<String, PendingDialog>()
    private val dialogReplyTo = ThreadLocal<Messenger?>()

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

            SpiderProtocol.MSG_DIALOG_UPDATE -> {
                handleDialogUpdate(message)
                true
            }

            SpiderProtocol.MSG_DIALOG_FINISH -> {
                val data = message.data ?: return@Handler true
                val dialogId = data.getString(SpiderProtocol.KEY_DIALOG_ID) ?: return@Handler true
                pendingDialogs[dialogId]?.future?.complete(
                    data.getString(SpiderProtocol.KEY_EVENT),
                )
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
        installDialogBridge()
        // JS 源的 getProxy()/js2Proxy() 需要本地 HTTP 服务；与 JAR/JS 同进程才能直接回传流
        ProxyServer.start(this, jsLoader)
        startKeepAlive()
    }

    /**
     * :spider 承担 JS/JAR 执行与本地代理，退后台后容易被系统回收。
     * 以 dataSync 前台服务保活，避免播放/直播代理中途失效。
     */
    private fun startKeepAlive() = runCatching {
        val channelId = "blinkbox_spider"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(channelId, "解析服务", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "保持 JS/JAR 解析与本地代理可用"
                    setShowBadge(false)
                },
            )
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("BlinkBox")
            .setContentText("解析与代理服务运行中")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onBind(intent: Intent?): IBinder {
        BootGuard.start()
        return messenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        pendingDialogs.values.forEach { runCatching { it.future.cancel(true) } }
        pendingDialogs.clear()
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

    /**
     * JAR 调用 `spider.dialog(...)` 时，把请求转发到主进程；
     * 主进程的 UI 再通过 MSG_DIALOG_UPDATE/FINISH 回到这里驱动 JAR 回调。
     */
    private fun installDialogBridge() {
        Dialog.handler = object : Dialog.Handler {
            override fun show(
                options: JSONObject,
                callback: Function<JSONObject, CompletableFuture<String>>?,
            ): CompletableFuture<String?> {
                val replyTo = dialogReplyTo.get()
                    ?: throw IllegalStateException("Dialog 只能在 JAR 调用线程中使用")
                val dialogId = UUID.randomUUID().toString()
                val future = CompletableFuture<String?>()
                pendingDialogs[dialogId] = PendingDialog(replyTo, future, callback)
                val payload = Bundle().apply {
                    putString(SpiderProtocol.KEY_DIALOG_ID, dialogId)
                    putString(SpiderProtocol.KEY_OPTIONS, options.toString())
                    putBoolean(SpiderProtocol.KEY_DIALOG_CALLBACK, callback != null)
                }
                try {
                    replyTo.send(
                        Message.obtain(null, SpiderProtocol.MSG_DIALOG_SHOW).apply {
                            data = payload
                        },
                    )
                } catch (error: Exception) {
                    pendingDialogs.remove(dialogId)
                    future.completeExceptionally(error)
                }
                future.whenComplete { _, _ ->
                    pendingDialogs.remove(dialogId)
                    if (future.isCancelled) {
                        runCatching {
                            val close = Bundle().apply {
                                putString(SpiderProtocol.KEY_DIALOG_ID, dialogId)
                            }
                            replyTo.send(
                                Message.obtain(null, SpiderProtocol.MSG_DIALOG_CLOSE).apply {
                                    data = close
                                },
                            )
                        }
                    }
                }
                return future
            }
        }
    }

    private fun handleDialogUpdate(message: Message) {
        val data = message.data ?: return
        val dialogId = data.getString(SpiderProtocol.KEY_DIALOG_ID) ?: return
        val pending = pendingDialogs[dialogId] ?: return
        val event = data.getString(SpiderProtocol.KEY_EVENT).orEmpty()
        val patched = CompletableFuture<String?>()
        val callback = pending.callback
        if (callback == null) {
            patched.complete(null)
        } else {
            runCatching { callback.apply(JSONObject(event)) }
                .onSuccess { result ->
                    result.whenComplete { value, error ->
                        if (error != null) {
                            patched.completeExceptionally(error)
                        } else {
                            patched.complete(value)
                        }
                    }
                }
                .onFailure { patched.completeExceptionally(it) }
        }
        patched.whenComplete { value, error ->
            val reply = Bundle().apply {
                putString(SpiderProtocol.KEY_DIALOG_ID, dialogId)
                putString(SpiderProtocol.KEY_PATCH, value)
                putString(SpiderProtocol.KEY_ERROR, error?.readable())
            }
            runCatching {
                pending.replyTo.send(
                    Message.obtain(null, SpiderProtocol.MSG_DIALOG_RESULT).apply {
                        this.data = reply
                    },
                )
            }
        }
    }

    private fun handle(message: Message) {        val data = message.data ?: return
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
            val watchdogTask = object : Runnable {
                override fun run() {
                    // 对话框打开期间等待用户输入，不能按普通超时处理
                    if (pendingDialogs.isNotEmpty()) {
                        watchdog.postDelayed(this, 5_000L)
                        return
                    }
                    Log.e(TAG, "Spider 调用超过 ${deadline}ms，结束 :spider 进程")
                    if (sha.isNotBlank()) BootGuard.markDisabled(sha, "Watchdog ${deadline}ms 超时")
                    Process.killProcess(Process.myPid())
                }
            }
            if (!utility) {
                watchdog.postDelayed(
                    watchdogTask,
                    deadline.coerceIn(MIN_DEADLINE_MS, MAX_DEADLINE_MS),
                )
            }
            try {
                val result = runCatching {
                    dialogReplyTo.set(replyTo)
                    try {
                        execute(data, sha)
                    } finally {
                        dialogReplyTo.remove()
                    }
                }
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
        DohResolver.setEnabled(data.getBoolean(SpiderProtocol.KEY_DOH, false))
        data.getString(SpiderProtocol.KEY_DOH_SERVERS)
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.let { DohResolver.updateServers(it) }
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
        val siteKey = data.getString(SpiderProtocol.KEY_SITE_KEY).orEmpty()
        // 冷却按「站点实例」而不是按 JAR 文件：同一个 JAR 里不同站点的类互不影响
        val instanceKey = "${sha.ifBlank { jarPath }}|$api|$extend|$siteKey"
        val retryAt = loadFailures[instanceKey]
        if (retryAt != null && retryAt > System.currentTimeMillis()) {
            // 只做短暂冷却，不永久熔断；到点自动重试
            throw IllegalStateException(
                "JAR 暂时不可用，稍后自动重试：${jarPath.substringAfterLast('/')}"
            )
        }
        if (jarPath.isBlank()) throw IllegalStateException("缺少 JAR 地址")
        val file = File(jarPath)
        if (!file.exists() || file.length() <= 0L) {
            throw IllegalStateException("JAR 不存在：${file.name}")
        }

        // loadSpider 不在 BootGuard 监测内 — 大 JAR 首次加载（DexClassLoader + DexFile 枚举）2~3s 是正常的
        // 按实例 key 加创建锁：不同 JAR/站点的首次加载可以并行，不再串行在全局锁上
        val spider = obtainSpider(file, sha, api, extend, siteKey)

        // BootGuard 只包真正的 Spider API 调用
        BootGuard.beforeCall(sha)
        try {
            return dispatch(spider, action, data)
        } finally {
            BootGuard.afterCall(sha)
        }
    }

    private fun dispatch(spider: Spider, action: String, data: Bundle): String = when (action) {
        SpiderProtocol.ACTION_HOME ->
            spider.homeContent(data.getBoolean(SpiderProtocol.KEY_FILTER)).orEmpty()
        SpiderProtocol.ACTION_HOME_VOD -> spider.homeVideoContent().orEmpty()
        SpiderProtocol.ACTION_CATEGORY -> {
            val extendMap = parseMap(data.getString(SpiderProtocol.KEY_EXTEND_MAP))
            spider.categoryContent(
                data.getString(SpiderProtocol.KEY_TID),
                data.getString(SpiderProtocol.KEY_PAGE).orEmpty(),
                data.getBoolean(SpiderProtocol.KEY_FILTER),
                extendMap,
            ).orEmpty()
        }

        SpiderProtocol.ACTION_DETAIL -> {
            val ids = parseList(data.getString(SpiderProtocol.KEY_IDS))
            spider.detailContent(ids).orEmpty()
        }

        SpiderProtocol.ACTION_SEARCH -> spider.searchContent(
            data.getString(SpiderProtocol.KEY_KEYWORD),
            data.getBoolean(SpiderProtocol.KEY_QUICK),
        ).orEmpty()

        SpiderProtocol.ACTION_PLAYER -> spider.playerContent(
            data.getString(SpiderProtocol.KEY_FLAG),
            data.getString(SpiderProtocol.KEY_URL).orEmpty(),
            parseList(data.getString(SpiderProtocol.KEY_VIP_FLAGS)),
        ).orEmpty()

        SpiderProtocol.ACTION_LIVE -> spider.liveContent(data.getString(SpiderProtocol.KEY_URL)).orEmpty()

        SpiderProtocol.ACTION_ACTION ->
            spider.action(data.getString(SpiderProtocol.KEY_ACTION_VALUE).orEmpty()).orEmpty()

        SpiderProtocol.ACTION_IS_VIDEO ->
            spider.isVideoFormat(data.getString(SpiderProtocol.KEY_URL)).toString()

        SpiderProtocol.ACTION_MANUAL_VIDEO_CHECK -> spider.manualVideoCheck().toString()

        SpiderProtocol.ACTION_JSON_EXT -> jsonExt(spider, data)

        SpiderProtocol.ACTION_JSON_EXT_MIX -> jsonExtMix(spider, data)

        else -> throw IllegalArgumentException("未知动作：$action")
    }

    /**
     * 配置里的 jxs / jx 解析器：从当前 JAR 的 ClassLoader 加载
     * `com.github.catvod.parser.Json<key>` 并调用静态 parse。
     */
    private fun jsonExt(spider: Spider, data: Bundle): String {
        val key = data.getString(SpiderProtocol.KEY_PARSER_KEY).orEmpty()
        if (key.isBlank()) return ""
        val jxs = parseStringMap(data.getString(SpiderProtocol.KEY_JXS))
        val url = data.getString(SpiderProtocol.KEY_URL).orEmpty()
        return runCatching {
            val clazz = loadParserClass(spider, "com.github.catvod.parser.Json$key")
            val method = clazz.getMethod(
                "parse",
                LinkedHashMap::class.java,
                String::class.java,
            )
            method.invoke(null, jxs, url)?.toString().orEmpty()
        }.onFailure {
            Log.w(TAG, "jsonExt($key) 调用失败：${it.readable()}")
        }.getOrDefault("")
    }

    /** 同 jsonExt，对应 `com.github.catvod.parser.Mix<key>`。 */
    private fun jsonExtMix(spider: Spider, data: Bundle): String {
        val key = data.getString(SpiderProtocol.KEY_PARSER_KEY).orEmpty()
        if (key.isBlank()) return ""
        val name = data.getString(SpiderProtocol.KEY_NAME).orEmpty()
        val flag = data.getString(SpiderProtocol.KEY_MIX_FLAG).orEmpty()
        val jxs = parseMixMap(data.getString(SpiderProtocol.KEY_JXS))
        val url = data.getString(SpiderProtocol.KEY_URL).orEmpty()
        return runCatching {
            val clazz = loadParserClass(spider, "com.github.catvod.parser.Mix$key")
            val method = clazz.getMethod(
                "parse",
                LinkedHashMap::class.java,
                String::class.java,
                String::class.java,
                String::class.java,
            )
            method.invoke(null, jxs, name, flag, url)?.toString().orEmpty()
        }.onFailure {
            Log.w(TAG, "jsonExtMix($key) 调用失败：${it.readable()}")
        }.getOrDefault("")
    }

    /**
     * 解析器类可能不在当前站点的 JAR 里（AVBox 会先查 recent 再查主 JAR）。
     * 这里先查当前 Spider 的 ClassLoader，再遍历所有已加载的 JAR。
     */
    private fun loadParserClass(spider: Spider, name: String): Class<*> {
        val own = spider.javaClass.classLoader
        if (own != null) {
            try {
                return own.loadClass(name)
            } catch (_: ClassNotFoundException) {
            }
        }
        for (loader in synchronized(loaders) { loaders.values.toList() }) {
            try {
                return loader.loadClass(name)
            } catch (_: ClassNotFoundException) {
            }
        }
        throw ClassNotFoundException(name)
    }

    private fun parseStringMap(raw: String?): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        if (raw.isNullOrBlank()) return map
        runCatching {
            JsonParser.parseString(raw).asJsonObject.entrySet().forEach { (key, value) ->
                map[key] = if (value.isJsonPrimitive) value.asString else value.toString()
            }
        }
        return map
    }

    private fun parseMixMap(raw: String?): LinkedHashMap<String, HashMap<String, String>> {
        val map = LinkedHashMap<String, HashMap<String, String>>()
        if (raw.isNullOrBlank()) return map
        runCatching {
            JsonParser.parseString(raw).asJsonObject.entrySet().forEach { (key, value) ->
                val item = HashMap<String, String>()
                if (value.isJsonObject) {
                    value.asJsonObject.entrySet().forEach { (name, text) ->
                        item[name] = if (text.isJsonPrimitive) text.asString else text.toString()
                    }
                }
                map[key] = item
            }
        }
        return map
    }

    private fun isJsApi(api: String): Boolean {
        val normalized = api.trim().lowercase()
        return normalized.endsWith(".js") ||
            normalized.contains(".js?") ||
            normalized.contains(".js;")
    }

    /** 取（必要时创建）Spider 实例；创建按实例 key 加锁，互不阻塞其他站点。 */
    private fun obtainSpider(
        file: File,
        sha: String,
        api: String,
        extend: String,
        siteKey: String,
    ): Spider {
        val key = "${sha.ifBlank { file.absolutePath }}|$api|$extend|$siteKey"
        synchronized(spiders) {
            spiders[key]?.let {
                JarProxyBridge.setRecent(sha.ifBlank { file.absolutePath })
                return it.spider
            }
        }
        val lock = instanceLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            synchronized(spiders) {
                spiders[key]?.let {
                    JarProxyBridge.setRecent(sha.ifBlank { file.absolutePath })
                    return it.spider
                }
            }
            val entry = loadSpider(file, sha, api, extend, siteKey)
            synchronized(spiders) { spiders[key] = entry }
            return entry.spider
        }
    }

    private fun loadSpider(
        jar: File,
        sha: String,
        api: String,
        extend: String,
        siteKey: String,
    ): SpiderEntry {
        val key = sha.ifBlank { jar.absolutePath }
        val instanceKey = "$key|$api|$extend|$siteKey"
        if (jar.canWrite()) {
            runCatching { jar.setReadOnly() }
        }
        // 每次 loadSpider 前清一次残留——ReLinker 解压的 .so 可能来自上次另一架构的 JAR
        runCatching { cleanStaleNativeArtifacts(cacheDir) }

        // ── 文件头魔数校验：拦截明显不是 JAR/DEX 的垃圾文件 ──
        // 被污染的配置会把 jar URL 填成 PNG/HTML/MP4/JSON，DexClassLoader 虽然能"加载"
        // 但 DexFile.entries() 会返回空 → findSpiderClasses 也找不到任何类。
        // 在下载层已经过了一次验（Http 200），这里零开销再验一次 ZIP header，
        // 避免后续 DexClassLoader/DexFile 抛出难读的 ClassNotFound。
        val header = runCatching {
            jar.inputStream().use { input ->
                val buf = ByteArray(8)
                input.read(buf, 0, 8)
                buf
            }
        }.getOrNull()
        val magic = header?.let { String(it, 0, minOf(4, it.size)) } ?: ""
        val isProbablyZip = magic.startsWith("PK")
        val isProbablyDex = magic.startsWith("dex")
        val isProbablyOat = magic.startsWith("\u000d\n\u0000\u0000")
        if (!isProbablyZip && !isProbablyDex && !isProbablyOat) {
            val suffix = jar.extension.ifBlank { "无后缀" }
            val msg =
                "JAR 文件头无效（$suffix，size=${jar.length()}，header=${header?.joinToString("") { "%02x".format(it) }}），可能 URL 被污染成了图片/HTML，拒绝加载：${jar.name}"
            Log.w(TAG, msg)
            markLoadFailure(instanceKey)
            throw IllegalStateException(msg)
        }

        // 硬校验 ZIP 结构（如果是 ZIP 的话）——避免 DexFile 在内部抛 ZipException 被吞掉
        if (isProbablyZip) {
            runCatching { ZipFile(jar).close() }.onFailure {
                val msg =
                    "JAR 不是有效的 ZIP/Dex 文件（可能下载不完整或被损坏），拒绝加载：${jar.name} size=${jar.length()}"
                Log.w(TAG, msg)
                markLoadFailure(instanceKey)
                throw IllegalStateException(msg)
            }
        }

        // ── DexClassLoader：对齐 AVBox JarLoader ──
        // AVBox 传了 cachePath 给 optimizedDirectory 和 librarySearchPath，
        // 让 ReLinker 解压的 so 和 Dex 优化输出都落在专用子目录，互不干扰。
        val jarOptimizedDir = File(codeCacheDir, "jar-${key.take(8)}")
        if (!jarOptimizedDir.exists()) runCatching { jarOptimizedDir.mkdirs() }

        val loader = synchronized(loaders) {
            loaders[key] ?: DexClassLoader(
                jar.absolutePath,
                jarOptimizedDir.absolutePath,
                jarOptimizedDir.absolutePath,  // librarySearchPath
                applicationContext.classLoader,  // parent = app 的 classLoader
            ).also { loaders[key] = it }
        }

        prepare(loader, key, jar, sha)

        val classes = findSpiderClasses(jar, api, loader)
        if (classes.isEmpty()) {
            // 即使是有效 ZIP/Dex，如果没有 Spider 子类，也是个没用的 JAR
            // （可能是纯工具库、或者真的架构不兼容导致类加载全炸）
            val msg = "JAR 中没有找到 Spider 子类（可能 JAR 损坏或 native so 不兼容导致类初始化全炸）"
            Log.w(TAG, msg)
            markLoadFailure(instanceKey)
            throw IllegalStateException(msg)
        }

        val simple = api.removePrefix("csp_").substringAfterLast('.').trim()
        // 只做精确/包含匹配；绝不随便挑第一个类 —— 同一个 JAR 里可能混有依赖 native 的类
        val target = classes.firstOrNull { it.simpleName.equals(simple, true) }
            ?: classes.firstOrNull { simple.isNotBlank() && it.simpleName.contains(simple, true) }
            ?: classes.singleOrNull()
        if (target == null) {
            val names = classes.joinToString(", ") { it.simpleName }.take(300)
            val msg = "JAR 中没有与 api=$api 匹配的 Spider 子类（候选：$names）"
            Log.w(TAG, msg)
            markLoadFailure(instanceKey)
            throw IllegalStateException(msg)
        }

        // ── newInstance → init ──
        // 与 AVBox / FongMi 对齐：任何异常只做短暂冷却，绝不永久熔断，
        // 避免一次依赖缺失、网络抖动或 initApi 版本差异就把整个 JAR 拉黑。
        val spider: Spider = try {
            val instance = target.getDeclaredConstructor().newInstance()
            instance as Spider
        } catch (linkage: LinkageError) {
            val chain = linkage.readable()
            Log.w(TAG, "JAR newInstance 失败（类缺失或 native 不兼容）", linkage)
            markLoadFailure(instanceKey)
            throw IllegalStateException("JAR 类初始化失败：${chain.take(800)}")
        } catch (throwable: Throwable) {
            val chain = throwable.readable()
            Log.w(TAG, "JAR newInstance 异常", throwable)
            markLoadFailure(instanceKey)
            throw IllegalStateException("JAR 类初始化异常：${chain.take(800)}")
        }

        try {
            spider.siteKey = siteKey
            // 与 FongMi 对齐：init 前注入 net/local，JAR 才能在 init 里直接使用
            spider.net = Net()
            spider.local = Local(siteKey.ifBlank { api })
            JarProxyBridge.bindSite(siteKey, key)
            JarProxyBridge.setRecent(key)
            // AVBox 顺序：先 initApi 再 init；initApi 失败不阻断 init（老 JAR 未必实现）
            runCatching { spider.initApi(spiderApi) }
                .onFailure { Log.w(TAG, "initApi 跳过：${it.readable()}") }
            val initStarted = System.currentTimeMillis()
            val initLogs = mutableListOf<String>()
            val previousSink = SpiderDebug.sink
            SpiderDebug.sink = { line -> synchronized(initLogs) { initLogs += line } }
            try {
                spider.init(applicationContext, extend)
            } finally {
                SpiderDebug.sink = previousSink
            }
            // 有些壳会自己吞掉初始化异常（只打一行日志然后返回空内容）。
            // Android 14+ 上最常见的是动态加载的 dex 可写被系统拒绝：
            // 把本次 init 新写出的 dex/apk/jar 设为只读，再给壳一次机会。
            val swallowedFailure = synchronized(initLogs) {
                initLogs.any { line ->
                    line.contains("初始化失败") || line.contains("init 失败", ignoreCase = true) ||
                        line.contains("Init.init 失败")
                }
            }
            if (swallowedFailure && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val changed = markDynamicCodeReadOnly(cacheDir, initStarted - 1_000L)
                if (changed > 0) {
                    Log.i(TAG, "检测到动态加载失败，已把 $changed 个 dex/apk 设为只读，重试 init")
                    runCatching { spider.init(applicationContext, extend) }
                }
            }
        } catch (throwable: Throwable) {
            val chain = throwable.readable()
            Log.w(TAG, "Spider init 失败", throwable)
            markLoadFailure(instanceKey)
            throw IllegalStateException("Spider 初始化失败：${chain.take(800)}")
        }

        loadFailures.remove(instanceKey)
        return SpiderEntry(spider)
    }

    /**
     * 记录一次加载失败，仅冷却 [LOAD_RETRY_MS] 后自动重试。
     * 冷却粒度为站点实例（jar+api+ext+siteKey），同一 JAR 的其他站点不受影响。
     */
    private fun markLoadFailure(instanceKey: String) {
        loadFailures[instanceKey] = System.currentTimeMillis() + LOAD_RETRY_MS
        Log.i(TAG, "JAR 加载失败，${LOAD_RETRY_MS / 1000}s 后自动重试：${instanceKey.take(24)}")
    }

    private fun prepare(loader: DexClassLoader, key: String, jar: File, sha: String) {
        if (!prepared.add(key)) return
        // Init 阶段可能有网络请求或死循环，用 BootGuard 打点
        BootGuard.beginInit(sha.ifBlank { jar.absolutePath })
        runCatching { invokeInit(loader) }
        BootGuard.endInit(sha.ifBlank { jar.absolutePath })
        runCatching { injectProxyPort(loader) }
        registerProxy(loader, key)
    }

    /**
     * 把本地代理端口注入 JAR 的 com.github.catvod.Proxy。
     * 部分 JAR 走的是自己的 Proxy.getUrl()，不注入就会拼出 127.0.0.1:-1。
     */
    private fun injectProxyPort(loader: DexClassLoader) {
        runCatching {
            val clazz = loader.loadClass("com.github.catvod.Proxy")
            clazz.getMethod("set", Int::class.javaPrimitiveType).invoke(null, com.github.catvod.Proxy.getPort())
        }.onFailure {
            if (it !is ClassNotFoundException) Log.w(TAG, "Proxy 端口注入跳过：${it.readable()}")
        }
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

    private fun registerProxy(loader: DexClassLoader, key: String) {
        runCatching {
            // 只注册静态方法，不要用空参数去调用：JAR 的 Proxy.proxy 对空 do 会直接 NPE
            val clazz = Class.forName(PROXY_CLASS, false, loader)
            val method = runCatching { clazz.getMethod("proxy", Map::class.java) }
                .getOrElse { clazz.getMethod("proxy", HashMap::class.java) }
            JarProxyBridge.register(key, method)
        }.onFailure { error ->
            if (error !is ClassNotFoundException) {
                Log.w(TAG, "Proxy 注册跳过：${error.readable()}")
            }
        }
    }

    private fun findSpiderClasses(jar: File, api: String, loader: DexClassLoader): List<Class<*>> {
        val hinted = linkedMapOf<String, Class<*>>()
        classHints(api).forEach { name ->
            runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { hinted[it.name] = it }
        }
        val direct = hinted.values.filter(::isSpiderClass)
        if (direct.isNotEmpty()) return direct

        // 提示类名没命中 Spider 时再枚举整个 JAR。
        // DexFile.entries() 返回 `com/foo/Bar`，必须转成点号后才能 Class.forName。
        val found = linkedMapOf<String, Class<*>>()
        val optimized = File(codeCacheDir, "enum-${jar.name.hashCode()}.dex")
        if (optimized.exists()) optimized.delete()
        runCatching {
            val dex = DexFile.loadDex(jar.absolutePath, optimized.absolutePath, 0)
            try {
                val entries = dex.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().replace('/', '.')
                    runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { found[it.name] = it }
                }
            } finally {
                dex.close()
            }
        }.onFailure { Log.w(TAG, "枚举 JAR 失败：${it.readable()}") }
        return found.values.filter(::isSpiderClass)
    }

    private fun isSpiderClass(clazz: Class<*>): Boolean =
        Spider::class.java.isAssignableFrom(clazz) &&
            !clazz.isInterface &&
            !Modifier.isAbstract(clazz.modifiers) &&
            Modifier.isPublic(clazz.modifiers)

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

    // ─── 残留清理 ──────────────────────────────

    /**
     * Android 14+ 不允许 DexClassLoader 加载可写的 dex/apk。
     * 壳类源通常自己下载并解压 classes.dex，宿主只能事后把它设为只读再重试 init。
     */
    private fun markDynamicCodeReadOnly(root: File, since: Long): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return 0
        var changed = 0
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty()) {
            val (dir, depth) = queue.removeLast()
            if (depth > 4) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    queue.add(child to depth + 1)
                    continue
                }
                val name = child.name.lowercase()
                if (!name.endsWith(".dex") && !name.endsWith(".apk") &&
                    !name.endsWith(".jar") && !name.endsWith(".zip")
                ) {
                    continue
                }
                if (child.lastModified() < since) continue
                if (!child.canWrite()) continue
                if (runCatching { child.setReadOnly() }.getOrDefault(false)) changed++
            }
        }
        return changed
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
                // 刚解压出来的 native 可能正被壳使用，避免并发加载时误删
                if (System.currentTimeMillis() - file.lastModified() < 5 * 60_000L) return@forEach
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
        const val NOTIFICATION_ID = 0x5B1D
        const val MAX_LOADERS = 12
        const val INIT_CLASS = "com.github.catvod.spider.Init"
        const val PROXY_CLASS = "com.github.catvod.spider.Proxy"
        const val DEFAULT_DEADLINE_MS = 25_000L
        const val MIN_DEADLINE_MS = 3_000L
        const val MAX_DEADLINE_MS = 60_000L
        const val INIT_RETRY_COUNT = 5
        const val INIT_RETRY_MS = 200L
        const val LOAD_RETRY_MS = 30_000L
        const val LANE_KEEP_ALIVE_SECONDS = 30L
    }
}
