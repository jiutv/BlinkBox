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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.EmptyHint
import com.blinkbox.tv.ui.components.posterBrush
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun LiveScreen(
    state: AppUiState,
    onPlay: (LiveChannel) -> Unit,
) {
    var selectedGroup by remember(state.liveGroups) { mutableStateOf(0) }
    val groups = state.liveGroups
    val channels = groups.getOrNull(selectedGroup)?.channels.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("电视直播", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(Modifier.width(12.dp))
            Text(
                text = if (state.demoMode) "演示频道 · 可在配置中接入直播源" else "共 ${groups.sumOf { it.channels.size }} 个频道",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.padding(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            groups.forEachIndexed { index, group ->
                val accent = LocalAccent.current
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (index == selectedGroup) Color(0xFF06070C) else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (index == selectedGroup) accent.primary else Color.White.copy(alpha = 0.05f))
                        .clickable { selectedGroup = index }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (channels.isEmpty()) {
            EmptyHint("暂无直播频道")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 210.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(channels, key = { it.name + it.url }) { channel ->
                    ChannelCard(channel = channel, onClick = { onPlay(channel) })
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(channel: LiveChannel, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(posterBrush(channel.artSeed)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LiveTv,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.group,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
    }
}
