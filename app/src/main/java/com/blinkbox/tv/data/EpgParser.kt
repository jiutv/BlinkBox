package com.blinkbox.tv.data

import android.util.Xml
import com.blinkbox.tv.model.EpgProgram
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 轻量 XMLTV 解析器，只提取频道、开始/结束时间和标题，足够直播页展示“正在播出/下一节目”。
 */
object EpgParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val shanghai: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    /** 112114 等按频道接口的日期参数（yyyy-MM-dd）。 */
    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .apply { timeZone = shanghai }
        .format(Date())

    /**
     * 解析按频道返回的 JSON 节目单，兼容常见字段：
     * { "channel_name": "...", "date": "...", "epgs": [{ "title": "...", "start": "19:00", "end": "19:30" }] }
     */
    fun parseJson(text: String, channelKey: String, date: String): Map<String, List<EpgProgram>> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return emptyMap()
        val channel = root.str("channel_name", "channelName", "channel") ?: channelKey
        val day = root.str("date") ?: date
        val array = (root["epgs"] ?: root["programs"] ?: root["list"])?.jsonArray
            ?: return emptyMap()
        val programs = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val title = obj.str("title", "name") ?: return@mapNotNull null
            val start = parseStart(day, obj.str("start", "start_time", "startTime").orEmpty())
            var end = parseStart(day, obj.str("end", "stop", "end_time", "endTime").orEmpty())
            if (start <= 0L) return@mapNotNull null
            if (end <= start) end = start + 30 * 60_000L
            EpgProgram(channel, title, start, end)
        }.sortedBy { it.startMs }
        return if (programs.isEmpty()) emptyMap() else mapOf(channel to programs)
    }

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        (this[key] as? JsonPrimitive)?.content
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun parseStart(day: String, raw: String): Long {
        if (raw.isBlank()) return 0L
        if (raw.contains('-') || raw.contains('T')) {
            val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm")
            return patterns.firstNotNullOfOrNull { pattern ->
                runCatching { SimpleDateFormat(pattern, Locale.US).parse(raw)?.time }.getOrNull()
            } ?: 0L
        }
        return parseClock(day, raw)
    }

    /** "HH:mm" / "HH:mm:ss"，支持 24:00、25:30 跨天。 */
    private fun parseClock(day: String, raw: String): Long {
        val parts = raw.trim().split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return 0L
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val second = parts.getOrNull(2)?.toIntOrNull() ?: 0
        val dayOffset = hour / 24
        val clock = "%02d:%02d:%02d".format(
            hour % 24,
            minute.coerceIn(0, 59),
            second.coerceIn(0, 59),
        )
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = shanghai }
        val base = runCatching { formatter.parse("$day $clock")?.time ?: 0L }.getOrDefault(0L)
        return if (base <= 0L) 0L else base + dayOffset * 86_400_000L
    }

    fun parse(xml: String): Map<String, List<EpgProgram>> {
        if (xml.isBlank()) return emptyMap()
        val result = mutableMapOf<String, MutableList<EpgProgram>>()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml.removePrefix("\uFEFF")))

        var event = parser.eventType
        var channelId: String? = null
        var startMs = 0L
        var endMs = 0L
        var inProgramme = false
        var inTitle = false
        var title: StringBuilder? = null

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "programme" -> {
                        inProgramme = true
                        channelId = parser.getAttributeValue(null, "channel")
                        startMs = parseTime(parser.getAttributeValue(null, "start"))
                        endMs = parseTime(parser.getAttributeValue(null, "stop"))
                        title = null
                        inTitle = false
                    }

                    "title" -> if (inProgramme) {
                        inTitle = true
                        title = StringBuilder()
                    }
                }

                XmlPullParser.TEXT -> if (inTitle) title?.append(parser.text)

                XmlPullParser.END_TAG -> when (parser.name) {
                    "title" -> inTitle = false
                    "programme" -> {
                        val id = channelId
                        val name = title?.toString()?.trim().orEmpty()
                        if (inProgramme && !id.isNullOrBlank() && name.isNotBlank() && startMs > 0L && endMs > startMs) {
                            result.getOrPut(id) { mutableListOf() }
                                .add(EpgProgram(id, name, startMs, endMs))
                        }
                        inProgramme = false
                        inTitle = false
                        title = null
                    }
                }
            }
            event = parser.next()
        }

        return result.mapValues { (_, list) ->
            list.sortedBy { it.startMs }.take(300)
        }
    }

    private fun parseTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val digits = raw.take(14)
        if (digits.length < 14) return 0L
        val zonePart = raw.drop(14).trim().take(5)
        val zone = if (zonePart.length == 5 && (zonePart[0] == '+' || zonePart[0] == '-')) {
            TimeZone.getTimeZone("GMT$zonePart")
        } else {
            TimeZone.getTimeZone("GMT+0000")
        }
        return runCatching {
            SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = zone }
                .parse(digits)
                ?.time ?: 0L
        }.getOrDefault(0L)
    }
}
