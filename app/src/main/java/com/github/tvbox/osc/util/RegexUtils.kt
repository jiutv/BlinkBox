package com.github.tvbox.osc.util

import java.util.HashMap
import java.util.Map
import java.util.regex.Pattern

object RegexUtils {

    private val patternCache: MutableMap<String, Pattern> = HashMap()

    @JvmStatic
    fun getPattern(regex: String): Pattern {
        return patternCache.getOrPut(regex) { Pattern.compile(regex) }
    }

    @JvmStatic
    fun getPattern(regex: String, flag: Int): Pattern {
        return patternCache.getOrPut(regex) { Pattern.compile(regex, flag) }
    }
}
