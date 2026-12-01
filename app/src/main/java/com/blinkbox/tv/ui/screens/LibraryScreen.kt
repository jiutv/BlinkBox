package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.SectionHeader
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText

@Composable
fun LibraryScreen(
    state: UiState,
    onOpenDetail: (MediaItem) -> Unit,
    onClearHistory: () -> Unit,
    onClearFavorites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 8.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column {
                Text("记录", color = BlinkText, fontSize = 28.sp)
                Text("收藏与观看记录都保存在本机", color = BlinkMuted, fontSize = 12.sp)
            }
        }

        item {
            SectionHeader(
                title = "收藏",
                subtitle = "${state.favorites.size} 部",
                trailing = {
                    if (state.favorites.isNotEmpty()) Text(
                        text = "清空收藏",
                        color = androidx.compose.ui.graphics.Color(0xFF8B5E3C),
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { onClearFavorites() },
                    )
                },
            )
        }
        item {
            if (state.favorites.isEmpty()) {
                EmptyHint("还没有收藏，在详情页按“收藏”即可加入")
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(state.favorites, key = { it.siteKey + it.id }) { favorite ->
                        val item = favorite.toMediaItem()
                        MediaCard(item = item, onClick = { onOpenDetail(item) })
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "观看记录",
                subtitle = "${state.history.size} 条",
                trailing = {
                    if (state.history.isNotEmpty()) Text(
                        text = "清空记录",
                        color = androidx.compose.ui.graphics.Color(0xFF8B5E3C),
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { onClearHistory() },
                    )
                },
            )
        }
        item {
            if (state.history.isEmpty()) {
                EmptyHint("播放过的内容会自动出现在这里")
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(state.history, key = { it.siteKey + it.id }) { entry ->
                        val item = entry.toMediaItem()
                        Column {
                            MediaCard(item = item, onClick = { onOpenDetail(item) })
                            Text(
                                text = "${entry.episodeName} · ${(entry.progress * 100).toInt()}%",
                                color = BlinkMuted,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(110.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = BlinkMuted, fontSize = 13.sp)
    }
}
