package com.github.tvbox.osc.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object BlinkShapes {
    val Radius8 = RoundedCornerShape(8.dp)
    val Radius12 = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(16.dp)
    val Dialog = RoundedCornerShape(20.dp)
    val OverlayTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val Capsule = RoundedCornerShape(percent = 50)
}

internal val BlinkMaterialShapes = Shapes(
    small = BlinkShapes.Radius8,
    medium = BlinkShapes.Radius12,
    large = BlinkShapes.Card,
    extraLarge = BlinkShapes.OverlayTop
)
