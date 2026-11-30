package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.PillButton
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.TagChip
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun LibraryScreen(
    state: AppUiState,
    accent: Color,
    onItem: (MediaItem) -> Unit,
    onClearHistory: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(tab) {
        delay(120)
        runCatching { firstFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 40.dp, end = 40.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "我的片库",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    text = "收藏 ${state.favorites.size} 部 · 最近播放 ${state.history.size} 部",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 12.sp,
                )
            }
            if (tab == 1 && state.history.isNotEmpty()) {
                PillButton(
                    text = "清空记录",
                    onClick = onClearHistory,
                    accent = accent,
                    primary = false,
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 40.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TagChip(
                text = "收藏",
                selected = tab == 0,
                accent = accent,
                onClick = { tab = 0 },
                focusRequester = firstFocus,
            )
            TagChip(
                text = "播放记录",
                selected = tab == 1,
                accent = accent,
                onClick = { tab = 1 },
            )
        }

        if (tab == 0) {
            if (state.favorites.isEmpty()) {
                MessagePane(
                    title = "还没有收藏",
                    subtitle = "在影片详情页点击「加入收藏」，喜欢的内容会出现在这里。",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(
                        state.favorites,
                        key = { _, favorite -> favorite.siteKey + "#" + favorite.id },
                    ) { _, favorite ->
                        MediaCard(
                            item = favorite.toMediaItem(),
                            accent = accent,
                            onClick = { onItem(favorite.toMediaItem()) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            if (state.history.isEmpty()) {
                MessagePane(
                    title = "还没有播放记录",
                    subtitle = "播放过的影片会自动记录进度，下次可以从上次的位置继续观看。",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.history, key = { it.siteKey + "#" + it.id }) { entry ->
                        HistoryRow(entry = entry, accent = accent, onClick = { onItem(entry.toMediaItem()) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    accent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.01f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.035f))
            .border(
                1.dp,
                if (focused) accent.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.07f),
                RoundedCornerShape(20.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterArt(
            item = entry.toMediaItem(),
            modifier = Modifier
                .width(72.dp)
                .aspectRatio(2f / 3f),
            corner = 12.dp,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = listOf(entry.siteName, entry.episodeName).filter { it.isNotBlank() }.joinToString(" · "),
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { entry.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = accent,
                trackColor = Color.White.copy(alpha = 0.10f),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "已观看 ${formatDuration(entry.positionMs)}" +
                    if (entry.durationMs > 0L) " / ${formatDuration(entry.durationMs)}" else "",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 11.sp,
            )
        }
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
