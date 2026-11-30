package com.blinkbox.tv.data

import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup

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

    private fun parseExtInf(line: String): Pending {
        val name = line.substringAfterLast(',').trim()
        return Pending(
            name = name.ifBlank { "直播频道" },
            logo = attribute(line, "tvg-logo"),
            group = attribute(line, "group-title"),
            tvgId = attribute(line, "tvg-id"),
            tvgName = attribute(line, "tvg-name"),
            catchup = attribute(line, "catchup") ?: attribute(line, "catchup-source"),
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
    )
}
