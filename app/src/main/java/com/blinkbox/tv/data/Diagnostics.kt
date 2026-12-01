package com.blinkbox.tv.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 应用内诊断日志：只保留最近 200 条，不写磁盘，不上传。
 */
object Diagnostics {

    private const val LIMIT = 200
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Synchronized
    fun log(tag: String, message: String) {
        val time = formatter.format(Date())
        _lines.update { current -> (current + "$time [$tag] $message").takeLast(LIMIT) }
    }

    fun clear() {
        _lines.value = emptyList()
    }
}
