package com.github.tvbox.osc.util

import java.util.HashMap
import java.util.regex.Pattern

object RegexUtils {
    private val patternCache: MutableMap<String, Pattern> = HashMap()

    @JvmStatic
    @Synchronized
    fun getPattern(regex: String): Pattern {
        return patternCache[regex] ?: Pattern.compile(regex).also { patternCache[regex] = it }
    }

    @JvmStatic
    @Synchronized
    fun getPattern(regex: String, flag: Int): Pattern {
        return patternCache[regex] ?: Pattern.compile(regex, flag).also { patternCache[regex] = it }
    }
}
