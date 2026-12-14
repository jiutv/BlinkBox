package com.github.tvbox.osc.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

data class BlinkTypography(
    val display: TextStyle,
    val title: TextStyle,
    val hero: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val sub: TextStyle,
    val caption: TextStyle
)

internal fun blinkTypography(scale: Float): BlinkTypography {
    return BlinkTypography(
        display = TextStyle(
            fontSize = 32.sp * scale,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.03).em
        ),
        title = TextStyle(fontSize = 26.sp * scale, fontWeight = FontWeight.Bold),
        hero = TextStyle(fontSize = 24.sp * scale, fontWeight = FontWeight.Bold),
        headline = TextStyle(fontSize = 20.sp * scale, fontWeight = FontWeight.SemiBold),
        body = TextStyle(fontSize = 15.sp * scale, fontWeight = FontWeight.Normal),
        sub = TextStyle(
            fontSize = 13.sp * scale,
            fontWeight = FontWeight.Normal,
            color = BlinkColors.TextSecondary
        ),
        caption = TextStyle(
            fontSize = 11.sp * scale,
            fontWeight = FontWeight.Normal,
            color = BlinkColors.TextTertiary
        )
    )
}

internal fun materialTypography(type: BlinkTypography): Typography {
    return Typography(
        displayLarge = type.display,
        titleLarge = type.title,
        headlineSmall = type.headline,
        bodyLarge = type.body,
        bodyMedium = type.sub,
        bodySmall = type.caption,
        labelSmall = type.caption
    )
}
