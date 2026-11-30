package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.MediaItem

private val ArtPalette = listOf(
    listOf(Color(0xFF2E4A7D), Color(0xFF141C33)),
    listOf(Color(0xFF51326E), Color(0xFF181027)),
    listOf(Color(0xFF1E5A55), Color(0xFF0C2320)),
    listOf(Color(0xFF6B3A46), Color(0xFF2A1219)),
    listOf(Color(0xFF3B4D72), Color(0xFF121826)),
    listOf(Color(0xFF63502A), Color(0xFF2A2110)),
)

private fun artGradient(seed: Int): List<Color> =
    ArtPalette[((seed % ArtPalette.size) + ArtPalette.size) % ArtPalette.size]

@Composable
fun PosterArt(
    item: MediaItem,
    modifier: Modifier = Modifier,
    corner: Dp = 18.dp,
    showPlayBadge: Boolean = false,
) {
    val palette = remember(item.artSeed) { artGradient(item.artSeed) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(palette)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = size.minDimension * 0.38f,
                center = Offset(size.width * 0.80f, size.height * 0.16f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.08f, size.height * 0.92f),
            )
        }
        Text(
            text = item.name.take(1),
            color = Color.White.copy(alpha = 0.16f),
            fontSize = 76.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.Center),
        )
        if (!item.poster.isNullOrBlank()) {
            AsyncImage(
                model = item.poster,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                    )
                )
        )
        if (showPlayBadge) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun MediaCard(
    item: MediaItem,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "mediaCardScale")
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                if (focused) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.035f)
            )
            .border(
                1.dp,
                if (focused) accent.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.07f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        PosterArt(
            item = item,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            corner = 14.dp,
            showPlayBadge = true,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = item.remarks ?: item.typeName ?: item.siteName,
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
