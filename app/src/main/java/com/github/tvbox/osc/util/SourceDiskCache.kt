package com.github.tvbox.osc.util

import com.github.tvbox.osc.bean.AbsSortXml
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.File

/**
 * 首屏磁盘缓存：首页站点分类 / 推荐、分类列表第一页。
 * 冷启动或切站点时先用本地内容渲染，网络结果回来再静默替换，做到点开就有内容。
 * 缓存放在应用 cache 目录，清空缓存 / 切配置时一并删除。
 */
object SourceDiskCache {
    /** 首页站点分类与推荐缓存时长（12 小时） */
    private const val SORT_TTL_MS = 12 * 60 * 60 * 1000L
    /** 分类列表第一页缓存时长（30 分钟） */
    private const val LIST_TTL_MS = 30 * 60 * 1000L
    /** 缓存文件数量上限，超出按修改时间删除最旧的 */
    private const val MAX_FILES = 24

    private const val DIR_NAME = "homecache"
    private const val KEY_SORT = "sort_"
    private const val KEY_LIST = "list_"

    private val gson = Gson()

    private fun dir(): File = File(FileUtils.getCachePath() + "/" + DIR_NAME)

    private fun fileOf(prefix: String, key: String): File = File(dir(), prefix + MD5.encode(key))

    /** 读取首页站点内容缓存，过期或解析失败返回 null */
    fun loadSort(sourceKey: String): AbsSortXml? {
        val element = read(fileOf(KEY_SORT, sourceKey), SORT_TTL_MS) ?: return null
        return try {
            gson.fromJson(element, AbsSortXml::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    /** 写入首页站点内容缓存（只保留分类与推荐内容，调用方需在后台线程） */
    fun saveSort(sourceKey: String, sortXml: AbsSortXml?) {
        if (sortXml == null) return
        val element = try {
            val root = JsonObject()
            root.addProperty("sourceKey", sourceKey)
            root.add("classes", gson.toJsonTree(sortXml.classes))
            val videos = sortXml.videoList
            if (videos != null) root.add("videoList", gson.toJsonTree(videos))
            root
        } catch (_: Throwable) {
            null
        }
        write(fileOf(KEY_SORT, sourceKey), element)
    }

    fun removeSort(sourceKey: String) {
        try {
            fileOf(KEY_SORT, sourceKey).delete()
        } catch (_: Throwable) {
        }
    }

    /** 读取分类列表首页原始响应（XML / JSON 原文），过期返回 null */
    fun loadList(key: String): String? {
        val element = read(fileOf(KEY_LIST, key), LIST_TTL_MS) ?: return null
        return try {
            if (element.isJsonPrimitive) element.asString else element.toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** 写入分类列表首页原始响应（调用方需在后台线程） */
    fun saveList(key: String, raw: String?) {
        if (raw.isNullOrEmpty()) return
        write(fileOf(KEY_LIST, key), JsonPrimitive(raw))
    }

    /** 分类列表首页是否已有未过期的缓存（预取前判断，命中就不再请求） */
    fun hasFreshList(key: String): Boolean = read(fileOf(KEY_LIST, key), LIST_TTL_MS) != null

    fun clear() {
        try {
            FileUtils.cleanDirectory(dir())
        } catch (_: Throwable) {
        }
    }

    /** 文件格式：{"t":时间戳,"d":内容}，先写临时文件再改名，避免读到半个文件 */
    private fun read(file: File, ttl: Long): JsonElement? {
        return try {
            if (!file.exists()) return null
            val root = JsonParser.parseString(file.readText()).asJsonObject
            val time = root.get("t")?.asLong ?: 0L
            if (System.currentTimeMillis() - time > ttl) {
                file.delete()
                return null
            }
            val data = root.get("d")
            if (data == null || data.isJsonNull) null else data
        } catch (_: Throwable) {
            null
        }
    }

    private fun write(file: File, data: JsonElement?) {
        if (data == null || data.isJsonNull) return
        try {
            val parent = file.parentFile ?: return
            if (!parent.exists() && !parent.mkdirs()) return
            val root = JsonObject()
            root.addProperty("t", System.currentTimeMillis())
            root.add("d", data)
            val tmp = File(parent, file.name + ".tmp")
            tmp.writeText(root.toString())
            file.delete()
            if (!tmp.renameTo(file)) tmp.delete()
            trim(parent)
        } catch (_: Throwable) {
        }
    }

    private fun trim(parent: File) {
        val files = parent.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        val sorted = files.sortedBy { it.lastModified() }
        for (index in 0 until sorted.size - MAX_FILES) {
            sorted[index].delete()
        }
    }
}
