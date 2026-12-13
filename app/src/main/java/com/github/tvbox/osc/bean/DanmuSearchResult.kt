package com.github.tvbox.osc.bean;

import android.text.TextUtils

class DanmuSearchResult(name: String?, url: String?, builtIn: Boolean) {
    private val nameValue: String? = name
    private val urlValue: String? = url
    private val builtInValue: Boolean = builtIn

    val name: String
        get() = if (TextUtils.isEmpty(nameValue)) url else nameValue!!

    val url: String
        get() = urlValue ?: ""

    val isBuiltIn: Boolean
        get() = builtInValue
}
