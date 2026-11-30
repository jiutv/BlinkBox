package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.EmptyHint
import com.blinkbox.tv.ui.components.focusGlow
import com.blinkbox.tv.ui.components.posterBrush
import com.blinkbox.tv.ui.theme.Ink
import com.blinkbox.tv.ui.theme.LocalAccent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    detail: MediaDetail?,
    loading: Boolean,
    favorite: Boolean,
    onPlay: (MediaDetail, Int, Int) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
) {
    if (loading || detail == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (loading) {
                CircularProgressIndicator(color = LocalAccent.current.primary)
            } else {
                EmptyHint("内容加载失败")
            }
        }
        return
    }

    val accent = LocalAccent.current
    var selectedGroup by remember(detail.item.id) { mutableStateOf(0) }
    val groups = detail.playGroups
    val groupEpisodes = detail.episodes.filter { it.group == groups.getOrNull(selectedGroup) }
        .ifEmpty { detail.episodes }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 40.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp)) {
            Box(
                Modifier
                    .width(212.dp)
                    .height(300.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(posterBrush(detail.item.artSeed)),
            ) {
                if (!detail.item.poster.isNullOrBlank()) {
                    AsyncImage(
                        model = detail.item.poster,
                        contentDescription = detail.item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = detail.item.name.take(2),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            Spacer(Modifier.width(26.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = detail.item.name,
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOfNotNull(
                        detail.item.year,
                        detail.item.area,
                        detail.item.typeName,
                        detail.item.score?.let { "评分 $it" },
                        detail.item.remarks,
                    ).forEach { InfoChip(it) }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = detail.content ?: "暂无简介",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                detail.director?.let {
                    Text(
                        text = "导演：$it",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.5f),
                    )
                }
                detail.actors?.let {
                    Text(
                        text = "主演：$it",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(15.dp))
                            .background(accent.primary)
                            .clickable { onPlay(detail, selectedGroup, 0) }
                            .padding(horizontal = 22.dp, vertical = 11.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Ink, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("立即播放", style = MaterialTheme.typography.labelLarge, color = Ink)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onToggleFavorite(detail.item) }
                            .padding(horizontal = 20.dp, vertical = 11.dp),
                    ) {
                        Icon(
                            imageVector = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (favorite) accent.primary else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (favorite) "已收藏" else "收藏",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        if (detail.episodes.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("选集", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.width(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEachIndexed { index, name ->
                        SelectChip(
                            text = name,
                            selected = index == selectedGroup,
                            onClick = { selectedGroup = index },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                groupEpisodes.forEachIndexed { index, episode ->
                    EpisodeChip(
                        text = episode.name,
                        onClick = { onPlay(detail, selectedGroup, index) },
                    )
                }
            }
        } else {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "该内容暂无可播放线路",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 28.dp),
            )
        }
    }
}

@Composable
private fun InfoChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White.copy(alpha = 0.72f),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun EpisodeChip(text: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .focusGlow(focused, accent.primary, shape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}
