package com.github.tvbox.osc.bean

import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.util.LinkedHashMap

class IJKCode {
    var name: String? = null
    var option: LinkedHashMap<String, String>? = null
    private var selected: Boolean = false

    fun selected(selected: Boolean) {
        this.selected = selected
        if (selected) Hawk.put(HawkConfig.IJK_CODEC, name)
    }

    fun isSelected(): Boolean = selected
}
