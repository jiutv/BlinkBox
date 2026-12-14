package com.github.tvbox.osc.util

import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.MemoryCategory
import com.github.tvbox.osc.base.App
import java.util.WeakHashMap

/**
 * 统一封面加载入口：按卡片实际像素尺寸请求、RGB_565 解码、相同规格不重复提交。
 */
object PosterLoader {

    private val loadedKeys = WeakHashMap<ImageView, String>()
    private var memoryConfigured = false

    fun applyMemoryBudget() {
        if (memoryConfigured) return
        try {
            Glide.get(App.getInstance()).setMemoryCategory(MemoryCategory.LOW)
        } catch (_: Throwable) {
            return
        }
        memoryConfigured = true
    }

    fun load(
        view: ImageView,
        url: String?,
        label: String?,
        widthPx: Int,
        heightPx: Int,
        radiusPx: Int
    ) {
        applyMemoryBudget()
        val key = "$url|${widthPx}x$heightPx|$radiusPx|$label"
        if (loadedKeys[view] == key) return
        loadedKeys[view] = key
        ImgUtil.load(url, view, radiusPx, widthPx, heightPx, label)
    }

    fun forget(view: ImageView) {
        loadedKeys.remove(view)
    }
}
