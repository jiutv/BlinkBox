package com.blinkbox.tv.spider

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.github.catvod.crawler.Spider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import java.io.File
import java.lang.reflect.Modifier
import java.util.concurrent.Executors

/**
 * 运行在独立 :spider 进程的 JAR 宿主。
 *
 * 主进程只通过 Messenger 发送动作，所有类加载、初始化和调用都在这里完成。
 * 故障只影响本进程，不会拖垮 UI 进程。
 */
class SpiderService : Service() {

    private val executor = Executors.newSingleThreadExecutor()
    private val gson = Gson()
    private val spiders = mutableMapOf<String, SpiderEntry>()
    private val looperHandler = Handler(Looper.getMainLooper()) { message ->
        if (message.what == SpiderProtocol.MSG_CALL) {
            handle(message)
            true
        } else {
            false
        }
    }
    private val messenger = Messenger(looperHandler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        spiders.values.forEach { runCatching { it.spider.destroy() } }
        spiders.clear()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun handle(message: Message) {
        val data = message.data ?: return
        val replyTo = message.replyTo ?: return
        val id = data.getString(SpiderProtocol.KEY_ID).orEmpty()
        executor.execute {
            val result = runCatching { execute(data) }
            val reply = Bundle().apply {
                putString(SpiderProtocol.KEY_ID, id)
                putBoolean(SpiderProtocol.KEY_OK, result.isSuccess)
                putString(SpiderProtocol.KEY_DATA, result.getOrNull().orEmpty())
                putString(SpiderProtocol.KEY_ERROR, result.exceptionOrNull()?.readable().orEmpty())
            }
            runCatching {
                replyTo.send(Message.obtain(null, SpiderProtocol.MSG_REPLY).apply { this.data = reply })
            }
        }
    }

    private fun execute(data: Bundle): String {
        val action = data.getString(SpiderProtocol.KEY_ACTION).orEmpty()
        if (action == SpiderProtocol.ACTION_PING) return "pong"

        val jar = data.getString(SpiderProtocol.KEY_JAR).orEmpty()
        val api = data.getString(SpiderProtocol.KEY_API).orEmpty()
        val extend = data.getString(SpiderProtocol.KEY_EXTEND).orEmpty()
        if (jar.isBlank()) throw IllegalStateException("缺少 JAR 地址")
        val file = File(jar)
        if (!file.exists()) throw IllegalStateException("JAR 不存在：${file.name}")

        val entry = spiders.getOrPut("$jar|$api|$extend") {
            loadSpider(file, api, extend)
        }
        val spider = entry.spider
        return when (action) {
            SpiderProtocol.ACTION_HOME -> spider.homeContent(data.getBoolean(SpiderProtocol.KEY_FILTER))
            SpiderProtocol.ACTION_CATEGORY -> {
                val extendMap = parseMap(data.getString(SpiderProtocol.KEY_EXTEND_MAP))
                spider.categoryContent(
                    data.getString(SpiderProtocol.KEY_TID),
                    data.getString(SpiderProtocol.KEY_PAGE),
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
                data.getString(SpiderProtocol.KEY_URL),
                parseList(data.getString(SpiderProtocol.KEY_VIP_FLAGS)),
            )

            else -> throw IllegalArgumentException("未知动作：$action")
        }.orEmpty()
    }

    private fun loadSpider(jar: File, api: String, extend: String): SpiderEntry {
        val loader = DexClassLoader(
            jar.absolutePath,
            codeCacheDir.absolutePath,
            null,
            javaClass.classLoader,
        )
        val classes = findSpiderClasses(jar, api, loader)
        if (classes.isEmpty()) {
            throw IllegalStateException("JAR 中没有找到 Spider 子类")
        }
        val hint = api.removePrefix("csp_").substringAfterLast('.').lowercase()
        val target = classes.firstOrNull { it.simpleName.lowercase().contains(hint) && hint.isNotBlank() }
            ?: classes.first()
        val instance = target.getDeclaredConstructor().newInstance()
        val spider = instance as Spider
        spider.init(this, extend)
        return SpiderEntry(spider)
    }

    private fun findSpiderClasses(jar: File, api: String, loader: DexClassLoader): List<Class<*>> {
        val found = linkedMapOf<String, Class<*>>()
        val hints = buildList {
            if (api.contains('.')) add(api)
            val simple = api.removePrefix("csp_")
            if (simple.isNotBlank()) {
                add("com.github.catvod.spider.$simple")
                add(simple)
            }
        }
        hints.forEach { name ->
            runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { found[it.name] = it }
        }
        if (found.isEmpty()) {
            val optimized = File(codeCacheDir, "spider-${jar.name.hashCode()}.dex")
            if (optimized.exists()) optimized.delete()
            runCatching {
                val dex = DexFile.loadDex(jar.absolutePath, optimized.absolutePath, 0)
                dex.entries().asSequence().forEach { name ->
                    runCatching { Class.forName(name, false, loader) }.getOrNull()?.let { clazz ->
                        found[clazz.name] = clazz
                    }
                }
                dex.close()
            }.onFailure {
                Log.w(TAG, "枚举 JAR 失败：${it.readable()}")
            }
        }
        return found.values.filter { clazz ->
            Spider::class.java.isAssignableFrom(clazz) &&
                !clazz.isInterface &&
                !Modifier.isAbstract(clazz.modifiers) &&
                Modifier.isPublic(clazz.modifiers)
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
            .take(500)

    private data class SpiderEntry(val spider: Spider)

    private companion object {
        const val TAG = "BlinkSpider"
    }
}
