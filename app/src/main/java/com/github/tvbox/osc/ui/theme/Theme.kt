package com.github.tvbox.osc.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration

data class BlinkThemeState(
    val accent: Color,
    val accentGradient: List<Color>,
    val blur: Boolean,
    val motion: BlinkMotion,
    val spanCount: Int,
    val fontScale: Float,
    val backgroundMode: Int,
    val homeLayout: Int,
    val showProgressOnCard: Boolean,
    val pack: BlinkThemePack,
    val prefs: UiPrefs
)

val LocalBlinkTheme = compositionLocalOf<BlinkThemeState> {
    error("BlinkTheme is not present")
}
val LocalBlinkTypography = compositionLocalOf { blinkTypography(UiPrefs.DEFAULT_FONT_SCALE.toFloat()) }

/**
 * 平板 / 宽屏自适应列数：手机（< 600dp）保持 base；之后可用宽度每多 320dp 增加一列，最多 max 列。
 * 避免手机竖屏的列数在平板上把卡片/内容拉得过宽。
 */
@Composable
fun adaptiveSpanCount(base: Int, max: Int = 8): Int {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(base, widthDp) {
        val extra = (widthDp - 600).coerceAtLeast(0) / 320
        (base + extra).coerceAtMost(max)
    }
}

@Composable
fun TvBoxTheme(
    prefs: UiPrefs = UiPrefs.shared,
    content: @Composable () -> Unit
) {
    val accentEntry = BlinkAccents.of(prefs.themeAccent)
    val accent = when {
        BlinkAccents.isCustom(prefs.themeAccent) ->
            BlinkAccents.parseHex(prefs.customAccentHex) ?: BlinkColors.Brand
        BlinkAccents.isFollowPoster(prefs.themeAccent) ->
            if (prefs.dynamicColor) prefs.posterAccent ?: BlinkColors.Brand else BlinkColors.Brand
        else -> accentEntry.color
    }
    val accentGradient = when {
        BlinkAccents.isCustom(prefs.themeAccent) -> listOf(
            accent,
            lerp(accent, BlinkColors.TextPrimary, 0.25f),
            BlinkColors.BrandSecondary
        )
        BlinkAccents.isFollowPoster(prefs.themeAccent) -> listOf(
            accent,
            BlinkColors.BrandGradientMiddle,
            BlinkColors.BrandSecondary
        )
        else -> listOf(accent, accentEntry.gradientMiddle, accentEntry.gradientEnd)
    }
    val type = remember(prefs.fontScale) { blinkTypography(prefs.fontScale) }
    val blinkTheme = BlinkThemeState(
        accent = accent,
        accentGradient = accentGradient,
        blur = prefs.blur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        motion = remember(prefs.motionLevel) { BlinkMotion(prefs.motionLevel) },
        spanCount = adaptiveSpanCount(prefs.spanCount),
        fontScale = prefs.fontScale,
        backgroundMode = prefs.bgMode,
        homeLayout = prefs.homeLayout,
        showProgressOnCard = prefs.showProgressOnCard,
        pack = BlinkThemePacks.of(prefs.themePack),
        prefs = prefs
    )
    val pack = BlinkThemePacks.of(prefs.themePack)
    BlinkColors.applyDark(pack.dark)
    val colorScheme = remember(accent, pack.dark) {
        if (pack.dark) darkColorScheme(
            primary = accent,
            onPrimary = BlinkColors.OnBrand,
            secondary = BlinkColors.BrandSecondary,
            onSecondary = BlinkColors.OnBrand,
            background = Color.Transparent,
            onBackground = BlinkColors.TextPrimary,
            surface = BlinkColors.Overlay,
            onSurface = BlinkColors.TextPrimary,
            surfaceVariant = BlinkColors.OverlayElevated,
            onSurfaceVariant = BlinkColors.TextSecondary,
            outline = BlinkColors.Divider,
            error = BlinkColors.Error,
            onError = Color.White
        ) else lightColorScheme(
            primary = accent,
            onPrimary = BlinkColors.OnBrand,
            secondary = BlinkColors.BrandSecondary,
            onSecondary = BlinkColors.OnBrand,
            background = Color.Transparent,
            onBackground = BlinkColors.TextPrimary,
            surface = BlinkColors.Card,
            onSurface = BlinkColors.TextPrimary,
            surfaceVariant = BlinkColors.Overlay,
            onSurfaceVariant = BlinkColors.TextSecondary,
            outline = BlinkColors.Divider,
            error = BlinkColors.Error,
            onError = Color.White
        )
    }
    CompositionLocalProvider(
        LocalBlinkTheme provides blinkTheme,
        LocalBlinkTypography provides type
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = materialTypography(type),
            shapes = BlinkMaterialShapes
        ) {
            key(prefs.themePack) {
                content()
            }
        }
    }
}

@Composable
fun UpdateThemeFromPoster(url: String?) {
    val prefs = LocalBlinkTheme.current.prefs
    LaunchedEffect(url, prefs.themeAccent, prefs.dynamicColor) {
        val color = if (prefs.themeAccent == 2 && prefs.dynamicColor) {
            PosterPalette.accent(url)
        } else {
            null
        }
        prefs.updatePosterAccent(color)
    }
}
