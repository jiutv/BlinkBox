package com.github.tvbox.osc.ui.theme

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color

/**
 * 品牌色：主色 + 配套渐变（主按钮、重点元素用）。
 *
 * id 与旧版本保持一致：0 青、1 紫、2 跟随海报；新色从 3 开始追加。
 */
data class BlinkAccent(
    val id: Int,
    val name: String,
    val color: Color,
    val gradientMiddle: Color,
    val gradientEnd: Color
)

object BlinkAccents {
    const val ID_FOLLOW_POSTER = 2
    const val ID_CUSTOM = 9

    val Cyan = BlinkAccent(0, "青", Color(0xFF22D3EE), Color(0xFF4CC9F0), Color(0xFFA78BFA))
    val Purple = BlinkAccent(1, "紫", Color(0xFFA78BFA), Color(0xFFC4B5FD), Color(0xFF22D3EE))
    val FollowPoster =
        BlinkAccent(ID_FOLLOW_POSTER, "跟随海报", Color(0xFF22D3EE), Color(0xFF4CC9F0), Color(0xFFA78BFA))
    val Blue = BlinkAccent(3, "蓝", Color(0xFF4C9AFF), Color(0xFF7CC0FF), Color(0xFF22D3EE))
    val Green = BlinkAccent(4, "绿", Color(0xFF34D399), Color(0xFF6EE7B7), Color(0xFF22D3EE))
    val Amber = BlinkAccent(5, "琥珀", Color(0xFFF5A524), Color(0xFFFBCB6B), Color(0xFFFB7185))
    val Rose = BlinkAccent(6, "玫瑰", Color(0xFFFB7185), Color(0xFFFDA4AF), Color(0xFFA78BFA))
    val Magenta = BlinkAccent(7, "品红", Color(0xFFE879F9), Color(0xFFF0ABFC), Color(0xFFA78BFA))
    val Silver = BlinkAccent(8, "银白", Color(0xFFE5E7EB), Color(0xFFF5F7FA), Color(0xFF9BA3AF))

    /** 展示顺序：青、紫、蓝、绿、琥珀、玫瑰、品红、银白、跟随海报 */
    val all = listOf(Cyan, Purple, Blue, Green, Amber, Rose, Magenta, Silver, FollowPoster)

    fun of(id: Int): BlinkAccent = all.firstOrNull { it.id == id } ?: Cyan

    fun isFollowPoster(id: Int): Boolean = id == ID_FOLLOW_POSTER

    fun isCustom(id: Int): Boolean = id == ID_CUSTOM

    /** 解析 #RRGGBB / RRGGBB，失败返回 null */
    fun parseHex(hex: String?): Color? {
        val value = hex?.trim()?.removePrefix("#") ?: return null
        if (value.length != 6) return null
        return try {
            Color(AndroidColor.parseColor("#$value"))
        } catch (th: Throwable) {
            null
        }
    }

    fun gradientOf(accent: BlinkAccent, base: Color): List<Color> =
        listOf(base, accent.gradientMiddle, accent.gradientEnd)
}
