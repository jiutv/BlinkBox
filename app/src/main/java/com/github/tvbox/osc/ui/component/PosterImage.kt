package com.github.tvbox.osc.ui.component

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.tvbox.osc.util.PosterLoader

private const val POSTER_RATIO_HINT = 4f / 3f

/** 统一封面：按实际像素尺寸请求，尺寸与地址未变化时不重复加载 */
@Composable
fun PosterImage(
    url: String?,
    label: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = BlinkComponent.CardRadius,
    /** true 时完整显示整张图（留边），否则按容器裁切填满 */
    fitContent: Boolean = false,
    /** 模糊半径，>0 且系统为 Android 12+ 时生效 */
    blurRadius: Float = 0f,
    /** 高清 ARGB_8888 加载（详情页全屏背景用），避免 RGB_565 色带与降采样发虚 */
    highQuality: Boolean = false
) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)
    BoxWithConstraints(modifier = modifier.clip(shape)) {
        val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val heightPx = with(density) {
            if (maxHeight.value.isFinite()) maxHeight.roundToPx() else (maxWidth * POSTER_RATIO_HINT).roundToPx()
        }.coerceAtLeast(1)
        val radiusPx = with(density) { cornerRadius.roundToPx() }
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    scaleType = if (fitContent) {
                        ImageView.ScaleType.FIT_CENTER
                    } else {
                        ImageView.ScaleType.CENTER_CROP
                    }
                    if (blurRadius > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRenderEffect(
                            RenderEffect.createBlurEffect(
                                blurRadius,
                                blurRadius,
                                Shader.TileMode.CLAMP
                            )
                        )
                    }
                }
            },
            update = { view ->
                PosterLoader.load(view, url, label, widthPx, heightPx, radiusPx, fitContent, highQuality)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** 3:4 封面比例 */
internal val PosterAspectRatio: Float = 3f / 4f

/** 主卡片圆角（Shape） */
internal val PosterCorner: RoundedCornerShape = RoundedCornerShape(16.dp)

/** 主卡片圆角（Dp，供图片请求使用） */
internal val PosterCornerRadius: Dp = 16.dp
