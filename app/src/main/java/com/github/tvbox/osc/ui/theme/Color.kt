package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

/** 乳白色液态玻璃 / 深色液态玻璃两套配色，随主题包切换 */
object BlinkColors {
    @Volatile
    var isDark: Boolean = false
        private set

    internal fun applyDark(value: Boolean) {
        isDark = value
    }

    val Background: Color
        get() = if (isDark) Color(0xFF0A0C10) else Color(0xFFF6E9E1)
    val Card: Color
        get() = if (isDark) Color(0xCC161A22) else Color(0xCCFFFBF8)
    val Overlay: Color
        get() = if (isDark) Color(0xF21A1F28) else Color(0xF2FFF8F3)
    val OverlayElevated: Color
        get() = if (isDark) Color(0xFF222836) else Color(0xFFFFFDFC)
    val Stroke: Color
        get() = if (isDark) Color(0x14FFFFFF) else Color(0x80FFFFFF)
    val Divider: Color
        get() = if (isDark) Color(0x1FFFFFFF) else Color(0x1A7A5A68)
    val TextPrimary: Color
        get() = if (isDark) Color(0xFFF5F7FA) else Color(0xFF2A1E26)
    val TextSecondary: Color
        get() = if (isDark) Color(0xFF9BA3AF) else Color(0xFF6C5862)
    val TextTertiary: Color
        get() = if (isDark) Color(0xFF6B7280) else Color(0xFF9B8790)
    val Brand: Color
        get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF9C7CFF)
    val BrandSecondary: Color
        get() = if (isDark) Color(0xFFFF86B8) else Color(0xFFFF86B8)
    val OnBrand: Color
        get() = Color.White
    val Warning: Color
        get() = if (isDark) Color(0xFFF5A524) else Color(0xFFE08A00)
    val Error: Color
        get() = if (isDark) Color(0xFFF2555A) else Color(0xFFE5484D)

    val BrandGradientMiddle: Color
        get() = if (isDark) Color(0xFFC4B5FD) else Color(0xFFC4A5FF)
    val BrandGradient: List<Color>
        get() = listOf(Brand, BrandGradientMiddle, BrandSecondary)
    val Glass: Color
        get() = if (isDark) Color(0xB8161A22) else Color(0xB8FFFAF5)
    val GhostFill: Color
        get() = if (isDark) Color(0x0FFFFFFF) else Color(0x142A1E26)
    val SelectedChip: Color
        get() = TextPrimary
    val OnSelectedChip: Color
        get() = if (isDark) Color(0xFF0A0C10) else Color(0xFFFFF8F4)
    val AccentSoft: Color
        get() = if (isDark) Color(0x24A78BFA) else Color(0x1FA07CFF)
    val SelectedDock: Color
        get() = if (isDark) Color(0x1FFFFFFF) else Color(0xC7FFFFFF)
    val Scrim: Color
        get() = if (isDark) Color(0xCC000000) else Color(0x99000000)
    val DockBg: Color
        get() = if (isDark) Color(0xD91A1F28) else Color(0xD9FFF9F5)
    val DockHighlight: Color
        get() = if (isDark) Color(0x24FFFFFF) else Color(0xC7FFFFFF)
}

/** 播放器 / 直播控制层专用深色令牌，浮在视频画面上保持可读性 */
object MediaColors {
    val Card = Color(0xFF12151C)
    val Overlay = Color(0xFF1A1F28)
    val OverlayElevated = Color(0xFF222836)
    val Stroke = Color(0x14FFFFFF)
    val Divider = Color(0x1FFFFFFF)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFF9BA3AF)
    val TextTertiary = Color(0xFF6B7280)
    val GhostFill = Color(0x0FFFFFFF)
    val Warning = Color(0xFFF5A524)
    val Glass = Color(0xB8161A22)
    val OnBrand = Color(0xFF04141A)
    val Scrim = Color(0xCC000000)
}
