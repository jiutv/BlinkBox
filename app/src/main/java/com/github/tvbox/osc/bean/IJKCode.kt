package com.github.tvbox.osc.bean

import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.util.LinkedHashMap

/**
 * @author pj567
 * @date :2021/3/8
 * @description:
 */
class IJKCode {
    var name: String? = null

    var option: LinkedHashMap<String, String>? = null

    private var selectedValue: Boolean = false

    fun selected(selected: Boolean) {
        this.selectedValue = selected
        if (selected) {
            Hawk.put(HawkConfig.IJK_CODEC, name)
        }
    }

    fun isSelected(): Boolean {
        return selectedValue
    }
}
