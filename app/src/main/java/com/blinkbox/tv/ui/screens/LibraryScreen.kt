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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun LibraryScreen(
    state: UiState,
    onOpenDetail: (MediaItem) -> Unit,
    onClearHistory: () -> Unit,
    onClearFavorites: () -> Unit,
    onRemoveHistory: (HistoryEntry) -> Unit,
    onRemoveFavorite: (Favorite) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = 历史, 1 = 收藏
    var confirmClear by remember { mutableStateOf(false) }
    val isHistory = tab == 0
    val history = state.history
    val favorites = state.favorites
    val isEmpty = if (isHistory) history.isEmpty() else favorites.isEmpty()

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 标题 + 右上角清空
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "记录",
                    color = BlinkText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = if (isEmpty) 0.03f else 0.07f))
                        .clickable(enabled = !isEmpty) { confirmClear = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "清空",
                        tint = if (isEmpty) BlinkMuted.copy(alpha = 0.35f) else BlinkText.copy(alpha = 0.9f),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // 左右两个胶囊：历史 / 收藏
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SegmentPill(
                    text = "历史",
                    count = history.size,
                    selected = isHistory,
                    accent = accent.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { tab = 0 },
                )
                SegmentPill(
                    text = "收藏",
                    count = favorites.size,
                    selected = !isHistory,
                    accent = accent.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { tab = 1 },
                )
            }
        }

        if (isEmpty) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    text = if (isHistory) "还没有观看记录" else "还没有收藏",
                    hint = if (isHistory) "播放过的内容会自动出现在这里" else "在播放页点「收藏」即可加入",
                )
            }
        } else if (isHistory) {
            items(history, key = { it.siteKey + ":" + it.id }) { entry ->
                val note = "${entry.episodeName} · ${(entry.progress * 100).toInt()}%"
                val item = entry.toMediaItem().copy(remarks = note)
                MediaCard(
                    item = item,
                    onClick = { onOpenDetail(item) },
                    onLongClick = { onRemoveHistory(entry) },
                )
            }
        } else {
            items(favorites, key = { it.siteKey + ":" + it.id }) { favorite ->
                val item = favorite.toMediaItem()
                MediaCard(
                    item = item,
                    onClick = { onOpenDetail(item) },
                    onLongClick = { onRemoveFavorite(favorite) },
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Color(0xFF1E1712),
            title = { Text(if (isHistory) "清空全部观看记录？" else "清空全部收藏？", color = BlinkText, fontSize = 16.sp) },
            text = {
                Text(
                    text = "此操作不可恢复",
                    color = BlinkMuted,
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (isHistory) onClearHistory() else onClearFavorites()
                }) {
                    Text("清空", color = Color(0xFFFF8A8A), fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("取消", color = BlinkMuted, fontSize = 13.sp)
                }
            },
        )
    }
}

@Composable
private fun SegmentPill(
    text: String,
    count: Int,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f))
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                color = if (selected) accent else BlinkMuted,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Spacer(Modifier.size(5.dp))
            Text(
                text = "$count",
                color = if (selected) accent.copy(alpha = 0.8f) else BlinkMuted.copy(alpha = 0.6f),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun EmptyState(text: String, hint: String) {
    val accent = LocalAccent.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 90.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 氛围 radial 光晕底
        Box(
            Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(60.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.primary.copy(alpha = 0.18f),
                            accent.primary.copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = accent.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(52.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(text = text, color = BlinkText.copy(alpha = 0.85f), fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            Text(text = hint, color = BlinkMuted.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}
