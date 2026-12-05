package com.github.catvod.utils

import android.content.Context
import android.content.SharedPreferences
import com.blinkbox.tv.spider.js.AppContextHolder
import java.security.MessageDigest

/**
 * FongMi catvod `com.github.catvod.utils.Local` 的兼容实现。
 *
 * 按 siteKey 隔离 SharedPreferences；宿主在 init 前把实例挂到 Spider.local。
 */
class Local(siteKey: String) {

    private val name: String = "spider_local_" + sha256(siteKey.ifBlank { "default" })

    fun get(key: String): String? = prefs()?.getString(key, null)

    fun set(key: String, value: String?) {
        val prefs = prefs() ?: return
        prefs.edit().putString(key, value.orEmpty()).apply()
    }

    fun delete(key: String) {
        prefs()?.edit()?.remove(key)?.apply()
    }

    fun clear() {
        prefs()?.edit()?.clear()?.apply()
    }

    private fun prefs(): SharedPreferences? =
        AppContextHolder.context()?.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16)
}
