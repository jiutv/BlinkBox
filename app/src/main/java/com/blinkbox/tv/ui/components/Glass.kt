package com.blinkbox.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.ui.theme.Ink
import com.blinkbox.tv.ui.theme.InkSoft
import com.blinkbox.tv.ui.theme.LocalAccent
import com.blinkbox.tv.ui.theme.LocalGlassStrength

@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    seed: Int = 0,
) {
    val accent = LocalAccent.current
    val alt = if (seed % 2 == 0) accent.secondary else accent.primary
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink, InkSoft, Ink)))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.primary.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.02f),
                    radius = w * 0.52f,
                ),
                radius = w * 0.52f,
                center = Offset(w * 0.16f, h * 0.02f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(alt.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.24f),
                    radius = w * 0.46f,
                ),
                radius = w * 0.46f,
                center = Offset(w * 0.86f, h * 0.24f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.glow.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(w * 0.62f, h * 0.95f),
                    radius = w * 0.55f,
                ),
                radius = w * 0.55f,
                center = Offset(w * 0.62f, h * 0.95f),
            )
        }
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val strength = LocalGlassStrength.current
    val topAlpha = 0.05f + 0.10f * strength
    val bottomAlpha = 0.015f + 0.04f * strength
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = topAlpha),
                        Color.White.copy(alpha = bottomAlpha),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(contentPadding),
        content = content,
    )
}

fun Modifier.focusGlow(
    focused: Boolean,
    accent: Color,
    shape: Shape,
): Modifier = this
    .then(
        if (focused) Modifier.background(accent.copy(alpha = 0.10f), shape) else Modifier,
    )
    .border(
        width = if (focused) 2.dp else 1.dp,
        color = if (focused) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f),
        shape = shape,
    )
