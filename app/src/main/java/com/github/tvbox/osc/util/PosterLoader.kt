package com.github.tvbox.osc.util

import android.app.ActivityManager
import android.content.Context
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
            Glide.get(App.getInstance()).setMemoryCategory(memoryCategory())
        } catch (_: Throwable) {
            return
        }
        memoryConfigured = true
    }

    /** 按设备内存档位选择图片缓存预算：内存足够就别一直压在最省的一档 */
    private fun memoryCategory(): MemoryCategory {
        return try {
            val am = App.getInstance().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            when {
                am.memoryClass >= 320 -> MemoryCategory.HIGH
                am.memoryClass >= 192 -> MemoryCategory.NORMAL
                else -> MemoryCategory.LOW
            }
        } catch (_: Throwable) {
            MemoryCategory.LOW
        }
    }

    fun load(
        view: ImageView,
        url: String?,
        label: String?,
        widthPx: Int,
        heightPx: Int,
        radiusPx: Int,
        fitContent: Boolean = false,
        highQuality: Boolean = false
    ) {
        applyMemoryBudget()
        val key = "$url|${widthPx}x$heightPx|$radiusPx|$label|$fitContent|$highQuality"
        if (loadedKeys[view] == key) return
        loadedKeys[view] = key
        if (fitContent) {
            // 完整展示整张封面：按 FIT_CENTER 解码为 ARGB_8888，避免裁切与 RGB_565 色带
            ImgUtil.load(url, view, radiusPx, widthPx, heightPx, label, ImageView.ScaleType.FIT_CENTER)
        } else if (highQuality) {
            ImgUtil.loadHighQuality(url, view, radiusPx, widthPx, heightPx, label)
        } else {
            ImgUtil.load(url, view, radiusPx, widthPx, heightPx, label)
        }
    }

    fun forget(view: ImageView) {
        loadedKeys.remove(view)
    }
}
