package com.github.tvbox.osc.util

import java.nio.charset.Charset
import java.util.regex.Pattern
import org.mozilla.universalchardet.UniversalDetector

object CharsetUtils {
    @JvmField
    val AVAILABLE_CHINESE_CHARSET_NAMES = arrayOf("GBK", "gb2312", "GB18030", "UTF-8", "Big5")

    private val CHINESE_COMMON_CHARACTER_PATTERN = Pattern.compile("的|一|是|了|我|不|人|在|他|有|这|个|上|们|来|到|时|大|地|为|子|中|你|说|生|国|年|着|就|那|和|要")

    @JvmStatic
    fun detect(content: ByteArray): Charset {
        val charset = universalDetect(content)
        if (!charset.isNullOrEmpty()) return Charset.forName(charset)

        var longestMatch = 0
        var best: String? = null
        for (cs in AVAILABLE_CHINESE_CHARSET_NAMES) {
            val temp = String(content, Charset.forName(cs))
            val matcher = CHINESE_COMMON_CHARACTER_PATTERN.matcher(temp)
            var count = 0
            while (matcher.find()) count++
            if (count > longestMatch) { longestMatch = count; best = cs }
        }
        return Charset.forName(best ?: "GB18030")
    }

    @JvmStatic
    fun universalDetect(content: ByteArray): String? {
        val detector = UniversalDetector(null)
        detector.handleData(content, 0, content.size)
        detector.dataEnd()
        return detector.detectedCharset
    }
}
