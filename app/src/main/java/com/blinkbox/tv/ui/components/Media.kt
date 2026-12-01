package com.blinkbox.tv.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
                color = BlinkText,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 手机版 MediaCard — 自适应宽度（调用者传 fillMaxWidth() 即可），2:3 海报。 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCard(
    item: MediaItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    var loading by remember(item.poster) { mutableStateOf(true) }
    var failed by remember(item.poster) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1A130E)),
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
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            color = BlinkText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!item.typeName.isNullOrBlank()) {
            Text(
                text = listOfNotNull(item.typeName, item.year).joinToString(" · "),
                color = BlinkMuted,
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
            Box(
                Modifier
                    .size(width = 4.dp, height = 18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LocalAccent.current.gradient()),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                color = BlinkText,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleLarge,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(text = subtitle, color = BlinkMuted, fontSize = 12.sp)
            }
        }
        trailing?.invoke()
    }
}
