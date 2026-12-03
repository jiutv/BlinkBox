package com.blinkbox.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent

/**
 * TVBox 常见图片地址附带请求头后缀：`url@Referer=xxx@User-Agent=xxx`。
 * Coil 不认识这种后缀，直接当 URL 会 404/403，这里拆成真实地址 + header。
 */
data class ImageSpec(val url: String, val headers: Map<String, String>)

private val IMAGE_HEADER_MARKERS = listOf("@Referer=", "@User-Agent=")

fun parseImageSpec(raw: String): ImageSpec {
    val text = raw.trim()
    val found = IMAGE_HEADER_MARKERS.mapNotNull { marker ->
        text.indexOf(marker, ignoreCase = true).takeIf { it >= 0 }?.let { it to marker }
    }.sortedBy { it.first }
    if (found.isEmpty()) return ImageSpec(text, emptyMap())
    val url = text.substring(0, found.first().first).trim()
    val headers = buildMap {
        found.forEachIndexed { index, (start, marker) ->
            val valueStart = start + marker.length
            val valueEnd = found.getOrNull(index + 1)?.first ?: text.length
            val value = text.substring(valueStart, valueEnd).trim().trim('`').trim()
            if (value.isNotEmpty()) {
                val name = if (marker.contains("referer", ignoreCase = true)) "Referer" else "User-Agent"
                put(name, value)
            }
        }
    }
    return ImageSpec(url, headers)
}

/** 把带 header 后缀的图片地址转成 Coil 可用的 model；普通地址原样返回。 */
@Composable
fun rememberImageModel(raw: String?): Any? {
    val context = LocalContext.current.applicationContext
    return remember(raw) {
        val value = raw?.takeIf { it.isNotBlank() } ?: return@remember null
        val spec = parseImageSpec(value)
        if (spec.headers.isEmpty()) {
            spec.url
        } else {
            ImageRequest.Builder(context)
                .data(spec.url)
                .apply { spec.headers.forEach { (name, header) -> setHeader(name, header) } }
                .build()
        }
    }
}

private val posterColors = listOf(
    Color(0xFF1B2A4A), Color(0xFF2A1B46), Color(0xFF12333A),
    Color(0xFF3A1B2A), Color(0xFF1F2E1B), Color(0xFF202A3D),
)

/** 评分文本归一化：只接受 0~10 的数值（如 "8.1"、"8.1分"、"8.1/10"）。 */
fun formatRating(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val value = Regex("""\d+(?:\.\d+)?""").find(text)?.value?.toFloatOrNull() ?: return null
    if (value <= 0f || value > 10f) return null
    return String.format(java.util.Locale.US, "%.1f", value)
}

/** 没有海报时按种子生成一张渐变艺术图。 */
@Composable
fun PosterArt(seed: Int, modifier: Modifier = Modifier, label: String = "") {
    val accent = LocalAccent.current
    val base = posterColors[(seed and 0x7fffffff) % posterColors.size]
    Box(
        modifier.background(
            Brush.linearGradient(
                colors = listOf(base, base.copy(alpha = 0.55f), Color(0xFF070A12)),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent.primary.copy(alpha = 0.32f), Color.Transparent),
                    ),
                ),
        )
        Box(
            Modifier
                .size((36 + seed % 40).dp)
                .clip(RoundedCornerShape(50))
                .background(accent.primary.copy(alpha = 0.18f))
                .border(1.dp, accent.primary.copy(alpha = 0.35f), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label.take(1).ifBlank { "B" },
                color = BlinkTheme.colors.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 手机版 MediaCard — 圆角 16dp，带按压反馈 + accent 发光边框。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCard(
    item: MediaItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    /** 观看进度（0~1），非空时在封面底部显示进度条。 */
    progress: Float? = null,
    /** 角标文案，例如「源失效」。 */
    badge: String? = null,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "cardScale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (pressed) accent.primary.copy(alpha = 0.55f) else BlinkTheme.colors.overlay.copy(alpha = 0.08f),
        animationSpec = tween(durationMillis = 140),
        label = "cardBorder",
    )

    var loading by remember(item.poster) { mutableStateOf(true) }
    var failed by remember(item.poster) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1A130E)),
        ) {
            if (item.poster.isNullOrBlank() || failed) {
                PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
            } else {
                AsyncImage(
                    model = rememberImageModel(item.poster),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { loading = false; failed = false },
                    onLoading = { loading = true },
                    onError = { loading = false; failed = true },
                )
                if (loading) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0x99070A12)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color(0xE605060A),
                        ),
                    ),
            )
            if (!item.remarks.isNullOrBlank()) {
                Text(
                    text = item.remarks.orEmpty(),
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            // 评分角标（参考 AVBox VodCard）：有 0~10 分才显示在右上角
            formatRating(item.score)?.let { rating ->
                Text(
                    text = rating,
                    color = Color(0xFFFFD166),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    color = Color(0xFFFF9A9A),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC3A1414))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(accent.primary.copy(alpha = 0.92f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = item.name,
            color = BlinkTheme.colors.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!item.typeName.isNullOrBlank()) {
            Text(
                text = listOfNotNull(item.typeName, item.year).joinToString(" · "),
                color = BlinkTheme.colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val accent = LocalAccent.current
            // 发光药丸代替原来的小方条
            Box(
                Modifier
                    .size(width = 6.dp, height = 18.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(accent.primary, accent.secondary),
                        ),
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                color = BlinkTheme.colors.text,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleLarge,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(text = subtitle, color = BlinkTheme.colors.muted, fontSize = 12.sp)
            }
        }
        trailing?.invoke()
    }
}
