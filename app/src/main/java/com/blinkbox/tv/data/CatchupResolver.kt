package com.blinkbox.tv.data

import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

/**
 * 直播回看（catchup）地址解析，语义对齐 AVBox 的 LiveEpgParser / LiveCatchupController。
 *
 * 支持的 catchup 写法：
 * - M3U `catchup-source` 模板，如 `http://host/pltv?start=${(b)yyyyMMddHHmmss}`；
 * - 配置 JSON 对象字符串 `{"source":"...","type":"default","replace":"/PLTV/,/TVOD/","regex":"..."}`；
 * - 频道未配置时使用分组级 catchup；
 * - 均未配置时回退到 `/PLTV/` 频道的 `playseek` 规则。
 */
object CatchupResolver {

    data class Config(
        val source: String = "",
        val type: String = "",
        val replace: String = "",
        val regex: String = "",
    )

    private val tokenPattern = Pattern.compile("(\\$?\\{[^}]*\\})")
    private val tagPattern = Pattern.compile("\\{([^}]*)\\}")
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun configOf(channel: LiveChannel?, group: LiveGroup?): Config? =
        parse(channel?.catchup) ?: parse(group?.catchup)

    /** 当前频道是否支持回看：有 source 时按 regex 过滤，否则仅 `/PLTV/` 频道可用。 */
    fun canCatchup(channel: LiveChannel, group: LiveGroup? = null): Boolean {
        val config = configOf(channel, group)
        if (config != null && config.source.isNotBlank()) {
            if (config.regex.isBlank()) return true
            return matchesRegex(channel, config.regex)
        }
        return channel.urls.ifEmpty { listOf(channel.url) }.any { it.contains("/PLTV/") }
    }

    /** 根据频道与节目单生成回看地址；不支持时返回 null。 */
    fun buildUrl(
        channel: LiveChannel,
        group: LiveGroup?,
        program: EpgProgram,
        playUrl: String = channel.url,
    ): String? {
        val config = configOf(channel, group)
        if (config != null && config.source.isNotBlank()) {
            if (config.regex.isNotBlank() && !matchesRegex(channel, config.regex)) return null
            return formatUrl(playUrl, config, program)
        }
        if (!playUrl.contains("/PLTV/")) return null
        val source = "?playseek=" +
            formatTime(program.startMs, "yyyyMMddHHmmss") + "-" +
            formatTime(program.endMs, "yyyyMMddHHmmss")
        return appendUrl(playUrl, "/PLTV/,/TVOD/", source)
    }

    fun parse(raw: String?): Config? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.startsWith("{")) {
            val obj = runCatching {
                json.parseToJsonElement(text) as? JsonObject
            }.getOrNull() ?: return null
            val config = Config(
                source = obj.str("source"),
                type = obj.str("type"),
                replace = obj.str("replace"),
                regex = obj.str("regex"),
            )
            return config.takeIf { it.source.isNotBlank() }
        }
        // `catchup="append"` 这类模式标记不是地址模板，忽略后走 /PLTV/ 回退
        if (!text.contains("://") && !text.contains('{') && !text.contains('?') && !text.contains('/')) {
            return null
        }
        return Config(source = text)
    }

    private fun formatUrl(playUrl: String, config: Config, program: EpgProgram): String {
        val source = formatSource(config.source, program)
        if (config.type.equals("default", ignoreCase = true)) return source
        return appendUrl(playUrl, config.replace, source)
    }

    /** 先按 `replace` 对直播地址做正则替换，再拼接回看参数（地址已有 `?` 时把参数里的 `?` 换成 `&`）。 */
    private fun appendUrl(url: String, replace: String, source: String): String {
        var replayUrl = url
        val parts = replace.split(",", limit = 2)
        if (parts.size == 2 && parts[0].isNotEmpty()) {
            replayUrl = runCatching {
                replayUrl.replace(Regex(parts[0]), parts[1])
            }.getOrDefault(replayUrl)
        }
        var finalSource = source
        val queryIndex = replayUrl.indexOf('?')
        if (queryIndex >= 0 && queryIndex < replayUrl.length - 1) {
            finalSource = finalSource.replace("?", "&")
        }
        return replayUrl + finalSource
    }

    private fun formatSource(source: String, program: EpgProgram): String {
        val matcher = tokenPattern.matcher(source)
        val result = StringBuffer()
        while (matcher.find()) {
            val token = matcher.group(1) ?: continue
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(formatToken(token, program)))
        }
        matcher.appendTail(result)
        return result.toString()
    }

    private fun formatToken(token: String, program: EpgProgram): String {
        val tag = tagPattern.matcher(token).takeIf { it.find() }?.group(1) ?: return ""
        return when {
            tag.startsWith("utcend:") -> (program.endMs / 1000).toString()
            tag.startsWith("utc:") -> (program.startMs / 1000).toString()
            else -> {
                val bracket = tag.indexOf(')')
                when {
                    tag.startsWith("(b") && bracket >= 0 ->
                        formatTime(program.startMs, tag.substring(bracket + 1))
                    tag.startsWith("(e") && bracket >= 0 ->
                        formatTime(program.endMs, tag.substring(bracket + 1))
                    else -> ""
                }
            }
        }
    }

    private fun formatTime(ms: Long, pattern: String): String {
        if (pattern == "timestamp") return (ms / 1000).toString()
        return runCatching {
            SimpleDateFormat(pattern, Locale.US).format(Date(ms))
        }.getOrDefault("")
    }

    private fun matchesRegex(channel: LiveChannel, regex: String): Boolean {
        val urls = channel.urls.ifEmpty { listOf(channel.url) }
        return urls.any { url ->
            runCatching {
                url.contains(regex) || Pattern.compile(regex).matcher(url).find()
            }.getOrDefault(false)
        }
    }

    private fun JsonObject.str(key: String): String {
        val value = this[key] as? JsonPrimitive ?: return ""
        return value.content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty()
    }
}
