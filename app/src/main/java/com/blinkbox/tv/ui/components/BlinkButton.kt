package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent

/**
 * 统一按钮风格：
 * - Primary：强调色实心，带同色柔和投影；
 * - Tonal：强调色浅底 + 描边，用于次重要动作；
 * - Ghost：跟随主题的卡片底 + 细描边，用于「重试 / 取消 / 导入」这类低频动作。
 *
 * 所有背景 / 描边都走主题 token，浅色与深色下都不会出现「白底看不见」的问题。
 */
enum class BlinkButtonStyle { Primary, Tonal, Ghost }

@Composable
fun BlinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BlinkButtonStyle = BlinkButtonStyle.Primary,
    enabled: Boolean = true,
) {
    val colors = BlinkTheme.colors
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "blinkButtonScale",
    )

    val shape = CircleShape
    val fade = if (enabled) 1f else 0.45f
    val background = when (style) {
        BlinkButtonStyle.Primary -> accent.primary.copy(alpha = if (pressed) 0.88f else 1f)
        BlinkButtonStyle.Tonal -> accent.primary.copy(alpha = if (pressed) 0.18f else 0.12f)
        BlinkButtonStyle.Ghost -> if (pressed) colors.deep else colors.card
    }.let { if (enabled) it else it.copy(alpha = it.alpha * fade) }
    val borderColor = when (style) {
        BlinkButtonStyle.Primary -> Color.Transparent
        BlinkButtonStyle.Tonal -> accent.primary.copy(alpha = 0.32f)
        BlinkButtonStyle.Ghost -> colors.line.copy(alpha = 0.14f)
    }.let { if (enabled) it else it.copy(alpha = it.alpha * fade) }
    val contentColor = when (style) {
        BlinkButtonStyle.Primary -> onAccentColor(accent.primary)
        BlinkButtonStyle.Tonal -> accent.primary
        BlinkButtonStyle.Ghost -> colors.text
    }.let { if (enabled) it else it.copy(alpha = fade) }

    val shadowModifier = if (style == BlinkButtonStyle.Primary && enabled) {
        Modifier.shadow(
            elevation = if (pressed) 3.dp else 6.dp,
            shape = shape,
            ambientColor = accent.primary,
            spotColor = accent.primary,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .scale(scale)
            .then(shadowModifier)
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 筛选 / 分类胶囊：未选中跟随主题卡片色，选中用强调色浅底 + 描边。 */
@Composable
fun BlinkChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
) {
    val colors = BlinkTheme.colors
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "blinkChipScale",
    )

    val shape = CircleShape
    val background = when {
        selected -> accent.primary.copy(alpha = 0.12f)
        pressed -> colors.deep
        else -> colors.card
    }
    val borderColor = if (selected) {
        accent.primary.copy(alpha = 0.45f)
    } else {
        colors.line.copy(alpha = 0.10f)
    }
    val contentColor = if (selected) accent.primary else colors.muted

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .height(32.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!trailingText.isNullOrBlank()) {
                Spacer(Modifier.width(5.dp))
                Text(
                    text = trailingText,
                    color = contentColor.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 根据背景亮度自动选择深色或白色前景，保证任意强调色下文字都可读。 */
private fun onAccentColor(background: Color): Color {
    val dark = Color(0xFF1B0E05)
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
    return if (contrast(background, dark) >= contrast(background, Color.White)) dark else Color.White
}
