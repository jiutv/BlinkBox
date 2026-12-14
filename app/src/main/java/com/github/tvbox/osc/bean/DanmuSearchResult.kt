package com.github.tvbox.osc.bean

import android.text.TextUtils

class DanmuSearchResult(
    private val rawName: String?,
    private val rawUrl: String?,
    private val builtInFlag: Boolean
) {

    val name: String
        get() = if (TextUtils.isEmpty(rawName)) url else rawName!!

    val url: String
        get() = rawUrl ?: ""

    @get:JvmName("isBuiltIn")
    val builtIn: Boolean
        get() = builtInFlag
}
