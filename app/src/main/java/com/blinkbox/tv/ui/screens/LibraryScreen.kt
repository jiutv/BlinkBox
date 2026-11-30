package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.EmptyHint
import com.blinkbox.tv.ui.components.MediaGrid
import com.blinkbox.tv.ui.components.posterBrush
import com.blinkbox.tv.ui.theme.LocalAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    state: AppUiState,
    onItemClick: (MediaItem) -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("收藏与历史", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${state.favorites.size} 部收藏 · ${state.history.size} 条记录",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Row(
            Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LibraryTab("我的收藏", tab == 0) { tab = 0 }
            LibraryTab("观看历史", tab == 1) { tab = 1 }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxSize()) {
            if (tab == 0) {
                if (state.favorites.isEmpty()) {
                    EmptyHint("还没有收藏内容", Modifier.align(Alignment.TopCenter))
                } else {
                    MediaGrid(
                        items = state.favorites.map(Favorite::toMediaItem),
                        onItemClick = onItemClick,
                    )
                }
            } else {
                if (state.history.isEmpty()) {
                    EmptyHint("还没有观看记录", Modifier.align(Alignment.TopCenter))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.history, key = { "${it.siteKey}_${it.id}" }) { entry ->
                            HistoryRow(entry = entry, onClick = { onItemClick(entry.toMediaItem()) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color(0xFF06070C) else Color.White.copy(alpha = 0.72f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.primary else Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

@Composable
private fun HistoryRow(entry: HistoryEntry, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(64.dp)
                .height(88.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(posterBrush(entry.artSeed)),
        ) {
            if (!entry.poster.isNullOrBlank()) {
                AsyncImage(
                    model = entry.poster,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${entry.episodeName.ifBlank { "未记录集数" }} · ${formatTime(entry.updatedAt)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.6f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(entry.progress.coerceAtLeast(0.02f))
                        .height(4.dp)
                        .background(Brush.horizontalGradient(listOf(accent.primary, accent.secondary))),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Box(
            Modifier
                .size(36.dp)
                .background(accent.primary.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${(entry.progress * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = accent.primary,
            )
        }
    }
}

private fun formatTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return runCatching {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
    }.getOrDefault("")
}
