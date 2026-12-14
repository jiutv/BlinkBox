package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

object BlinkColors {
    val Background = Color(0xFF0A0C10)
    val Card = Color(0xFF12151C)
    val Overlay = Color(0xFF1A1F28)
    val OverlayElevated = Color(0xFF222836)
    val Stroke = Color(0x14FFFFFF)
    val Divider = Color(0x1FFFFFFF)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFF9BA3AF)
    val TextTertiary = Color(0xFF6B7280)
    val Brand = Color(0xFF22D3EE)
    val BrandSecondary = Color(0xFFA78BFA)
    val OnBrand = Color(0xFF04141A)
    val Warning = Color(0xFFF5A524)
    val Error = Color(0xFFF2555A)

    val BrandGradientMiddle = Color(0xFF4CC9F0)
    val BrandGradient = listOf(Brand, BrandGradientMiddle, BrandSecondary)
    val Glass = Color(0xB8161A22)
    val GhostFill = Color(0x0FFFFFFF)
    val SelectedChip = TextPrimary
    val OnSelectedChip = Background
    val AccentSoft = Color(0x2422D3EE)
    val SelectedDock = Color(0x1AFFFFFF)
    val Scrim = Color(0xCC000000)
}
