package com.blinkbox.tv.data

import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * 直播源解析：同时支持 M3U（#EXTINF）与常见 TXT（`分组,#genre#` + `名称,地址`）格式。
 */
object LiveParser {

    fun epgUrl(text: String): String? {
        val header = text.lineSequence()
            .firstOrNull { it.trimStart().startsWith("#EXTM3U", ignoreCase = true) }
            ?: return null
        return attribute(header, "x-tvg-url")
            ?: attribute(header, "tvg-url")
            ?: attribute(header, "url-tvg")
    }

    fun parse(text: String, group: LiveGroup): List<LiveChannel> {
        val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val parsed = runCatching { parseJson(trimmed, group) }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        val channels = mutableListOf<LiveChannel>()
        var pending: Pending? = null
        var currentGroup = group.name

        text.lineSequence().forEach { raw ->
            var line = raw.trim()
            if (line.startsWith("\uFEFF")) line = line.substring(1).trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pending = parseExtInf(line)
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    currentGroup = line.substringAfter(':').trim().ifBlank { currentGroup }
                }
                line.startsWith("#") -> Unit
                line.contains("#genre#") -> {
                    val name = line.substringBefore(',').trim()
                    if (name.isNotBlank()) currentGroup = name
                }
                pending != null -> {
                    val item = pending!!
                    channels += item.toChannel(line, currentGroup)
                    pending = null
                }
                else -> {
                    val index = line.indexOf(',')
                    if (index <= 0) return@forEach
                    val name = line.substring(0, index).trim()
                    val url = line.substring(index + 1).trim()
                    if (name.isBlank() || !isStream(url)) return@forEach
                    channels += LiveChannel(
                        name = name,
                        url = url,
                        group = currentGroup,
                        artSeed = name.hashCode().and(0x7fffffff) % 97,
                    )
                }
            }
        }
        return channels.distinctBy { it.name to it.url }
    }

    /** 直播 spider 常见返回：`[{group/name, channels:[{name, urls, logo, ...}]}]`。 */
    private fun parseJson(text: String, fallback: LiveGroup): List<LiveChannel> {
        val root = json.parseToJsonElement(text)
        val groups = when (root) {
            is JsonArray -> root
            is JsonObject -> JsonArray(listOf(root))
            else -> return emptyList()
        }
        val out = mutableListOf<LiveChannel>()
        groups.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val groupName = obj.text("group") ?: obj.text("name") ?: fallback.name
            val channels = obj["channels"] as? JsonArray
                ?: obj["channel"] as? JsonArray
                ?: return@forEach
            channels.forEach { channelElement ->
                val channel = channelElement as? JsonObject ?: return@forEach
                val name = channel.text("name") ?: return@forEach
                val urls = channel.texts("urls", "url")
                if (urls.isEmpty()) return@forEach
                out += LiveChannel(
                    name = name,
                    url = urls.first(),
                    logo = channel.text("logo"),
                    group = channel.text("group") ?: groupName,
                    artSeed = name.hashCode().and(0x7fffffff) % 97,
                    tvgId = channel.text("tvg-id", "tvgId"),
                    tvgName = channel.text("tvg-name", "tvgName"),
                    catchup = channel.catchup(),
                    urls = urls,
                    ua = channel.text("ua"),
                    headers = channel.headers(),
                    playerType = channel.text("playerType")?.toIntOrNull(),
                )
            }
        }
        return out.distinctBy { it.name to it.url }
    }

    private fun JsonObject.text(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            when (val value = this[key]) {
                is JsonPrimitive -> value.content.takeIf { it.isNotBlank() }
                is JsonArray -> (value.firstOrNull() as? JsonPrimitive)
                    ?.content?.takeIf { it.isNotBlank() }
                else -> null
            }
        }

    /** 频道的 `urls` 既可能是数组，也可能是单个字符串。 */
    private fun JsonObject.texts(vararg keys: String): List<String> {
        for (key in keys) {
            when (val value = this[key]) {
                is JsonArray -> {
                    val list = value.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
                        .filter { it.isNotEmpty() }
                    if (list.isNotEmpty()) return list
                }
                is JsonPrimitive -> {
                    val text = value.content.trim()
                    if (text.isNotEmpty()) return listOf(text)
                }
                else -> Unit
            }
        }
        return emptyList()
    }

    /** 频道级回看配置：`catchup` 可能是字符串，也可能是 `{source,type,replace,regex}` 对象。 */
    private fun JsonObject.catchup(): String? {
        val value = this["catchup-source"] ?: this["catchup"] ?: return null
        return when (value) {
            is JsonPrimitive -> value.content.takeIf { it.isNotBlank() }
            else -> value.toString()
        }
    }

    /** 频道级 header，支持对象或 JSON 字符串。 */
    private fun JsonObject.headers(): Map<String, String> {
        val value = this["header"] ?: this["headers"] ?: return emptyMap()
        return runCatching {
            when (value) {
                is JsonObject -> value.mapNotNull { (key, element) ->
                    (element as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                        ?.let { key to it }
                }.toMap()

                is JsonPrimitive -> {
                    val json = json.parseToJsonElement(value.content).jsonObject
                    json.mapNotNull { (key, element) ->
                        (element as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                            ?.let { key to it }
                    }.toMap()
                }

                else -> emptyMap()
            }
        }.getOrDefault(emptyMap())
    }

    private fun parseExtInf(line: String): Pending {
        val name = line.substringAfterLast(',').trim()
        val referer = attribute(line, "http-referrer") ?: attribute(line, "http-referer")
        return Pending(
            name = name.ifBlank { "直播频道" },
            logo = attribute(line, "tvg-logo"),
            group = attribute(line, "group-title"),
            tvgId = attribute(line, "tvg-id"),
            tvgName = attribute(line, "tvg-name"),
            catchup = catchupOf(line),
            ua = attribute(line, "http-user-agent"),
            headers = if (referer != null) mapOf("Referer" to referer) else emptyMap(),
        )
    }

    private fun Pending.toChannel(url: String, fallbackGroup: String): LiveChannel {
        val title = name.ifBlank { tvgName ?: url }
        return LiveChannel(
            name = title,
            url = url,
            logo = logo,
            group = group ?: fallbackGroup,
            artSeed = title.hashCode().and(0x7fffffff) % 97,
            tvgId = tvgId,
            tvgName = tvgName,
            catchup = catchup,
            urls = listOf(url),
            ua = ua,
            headers = headers,
        )
    }

    private fun isStream(url: String): Boolean =
        url.startsWith("http://", true) ||
            url.startsWith("https://", true) ||
            url.startsWith("rtmp://", true) ||
            url.startsWith("rtsp://", true) ||
            url.startsWith("//") ||
            url.startsWith("rtp://", true) ||
            url.startsWith("udp://", true)

    /**
     * `catchup` 在部分 M3U 里只是模式标记（append/shift），真正地址在 `catchup-source`。
     * 优先取 `catchup-source`，其余情况只在 `catchup` 看起来像地址模板时才使用。
     */
    private fun catchupOf(line: String): String? {
        attribute(line, "catchup-source")?.let { return it }
        val value = attribute(line, "catchup") ?: return null
        return value.takeIf {
            it.contains("://") || it.contains('{') || it.contains('?') || it.contains('/')
        }
    }

    private fun attribute(line: String, key: String): String? {
        val token = "$key=\""
        val start = line.indexOf(token, ignoreCase = true)
        if (start < 0) return null
        val valueStart = start + token.length
        val end = line.indexOf('"', valueStart)
        if (end <= valueStart) return null
        return line.substring(valueStart, end).trim().takeIf { it.isNotBlank() }
    }

    private data class Pending(
        val name: String,
        val logo: String?,
        val group: String?,
        val tvgId: String?,
        val tvgName: String?,
        val catchup: String?,
        val ua: String?,
        val headers: Map<String, String>,
    )

    private val json = Json { isLenient = true; ignoreUnknownKeys = true }
}
