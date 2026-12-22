package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

/** 乳白色液态玻璃主题的全局颜色令牌 */
object BlinkColors {
    val Background = Color(0xFFF6E9E1)
    val Card = Color(0xCCFFFBF8)
    val Overlay = Color(0xF2FFF8F3)
    val OverlayElevated = Color(0xFFFFFDFC)
    val Stroke = Color(0x80FFFFFF)
    val Divider = Color(0x1A7A5A68)
    val TextPrimary = Color(0xFF2A1E26)
    val TextSecondary = Color(0xFF6C5862)
    val TextTertiary = Color(0xFF9B8790)
    val Brand = Color(0xFF9C7CFF)
    val BrandSecondary = Color(0xFFFF86B8)
    val OnBrand = Color.White
    val Warning = Color(0xFFE08A00)
    val Error = Color(0xFFE5484D)

    val BrandGradientMiddle = Color(0xFFC4A5FF)
    val BrandGradient = listOf(Brand, BrandGradientMiddle, BrandSecondary)
    val Glass = Color(0xB8FFFAF5)
    val GhostFill = Color(0x142A1E26)
    val SelectedChip = TextPrimary
    val OnSelectedChip = Color(0xFFFFF8F4)
    val AccentSoft = Color(0x1FA07CFF)
    val SelectedDock = Color(0xC7FFFFFF)
    val Scrim = Color(0x99000000)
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
