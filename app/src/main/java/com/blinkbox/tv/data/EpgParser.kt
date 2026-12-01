package com.blinkbox.tv.data

import android.util.Xml
import com.blinkbox.tv.model.EpgProgram
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 轻量 XMLTV 解析器，只提取频道、开始/结束时间和标题，足够直播页展示“正在播出/下一节目”。
 */
object EpgParser {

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
