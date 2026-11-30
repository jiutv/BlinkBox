package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.TagChip
import kotlinx.coroutines.delay

@Composable
fun LiveScreen(
    state: AppUiState,
    accent: Color,
    onPlay: (LiveChannel) -> Unit,
) {
    val groups = state.config?.lives.orEmpty().filter { it.channels.isNotEmpty() }
    if (groups.isEmpty()) {
        MessagePane(
            title = "暂无直播频道",
            subtitle = "当前配置源没有提供可用的直播列表，可以在设置中换一个配置源。",
        )
        return
    }

    var selectedIndex by remember(groups.size) { mutableIntStateOf(0) }
    val group = groups.getOrNull(selectedIndex) ?: groups.first()
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(group.name) {
        delay(120)
        runCatching { firstFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            text = "直播",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(start = 40.dp, end = 40.dp, top = 6.dp),
        )
        if (groups.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(groups, key = { it.name }) { item ->
                    TagChip(
                        text = item.name,
                        selected = item.name == group.name,
                        accent = accent,
                        onClick = { selectedIndex = groups.indexOf(item) },
                    )
                }
            }
        } else {
            Spacer(Modifier.padding(top = 12.dp))
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 180.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(group.channels, key = { _, channel -> channel.url + channel.name }) { index, channel ->
                MediaCard(
                    item = MediaItem(
                        id = channel.url,
                        name = channel.name,
                        siteKey = "live",
                        siteName = channel.group,
                        poster = channel.logo,
                        remarks = channel.group,
                        artSeed = channel.artSeed,
                    ),
                    accent = accent,
                    onClick = { onPlay(channel) },
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (index == 0) firstFocus else null,
                )
            }
        }
    }
}

@Composable
private fun RowSpacer() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {}
}
