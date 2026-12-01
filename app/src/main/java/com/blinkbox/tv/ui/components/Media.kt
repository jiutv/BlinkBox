package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

private val posterColors = listOf(
    Color(0xFF1B2A4A), Color(0xFF2A1B46), Color(0xFF12333A),
    Color(0xFF3A1B2A), Color(0xFF1F2E1B), Color(0xFF202A3D),
)

/** 默认卡片宽度，调用者传 fillMaxWidth() 会覆盖它。 */
private val DEFAULT_WIDTH = 140.dp

/** 没有海报时按种子生成一张渐变艺术图，保证离线也有完整视觉。 */
@Composable
fun PosterArt(seed: Int, modifier: Modifier = Modifier, label: String = "") {
    val accent = LocalAccent.current
    val base = posterColors[(seed and 0x7fffffff) % posterColors.size]
    Box(
        modifier
            .background(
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
                color = BlinkText,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun MediaCard(
    item: MediaItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var loading by remember(item.poster) { mutableStateOf(true) }
    var failed by remember(item.poster) { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(160), label = "cardScale")
    val accent = LocalAccent.current
    Column(
        modifier = Modifier
            .width(DEFAULT_WIDTH)
            .then(modifier)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1A130E))
                .border(
                    width = if (focused) 2.dp else 0.dp,
                    color = if (focused) accent.primary else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                ),
        ) {
            if (item.poster.isNullOrBlank() || failed) {
                PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
            } else {
                AsyncImage(
                    model = item.poster,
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
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.name,
            color = if (focused) accent.primary else BlinkText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (!item.typeName.isNullOrBlank()) {
            Text(
                text = listOfNotNull(item.typeName, item.year).joinToString(" · "),
                color = BlinkMuted,
                fontSize = 11.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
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
            Box(
                Modifier
                    .size(width = 4.dp, height = 20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LocalAccent.current.gradient()),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                color = BlinkText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleLarge,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(text = subtitle, color = BlinkMuted, fontSize = 12.sp)
            }
        }
        trailing?.invoke()
    }
}
