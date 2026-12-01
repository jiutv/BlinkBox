package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    detail: MediaDetail?,
    loading: Boolean,
    error: String?,
    isFavorite: Boolean,
    sourceCandidates: List<MediaItem>,
    sourceSearching: Boolean,
    onFindSources: () -> Unit,
    onSwitchSource: (MediaItem) -> Unit,
    onRetry: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlay: (List<Episode>, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    if (detail == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (loading) {
                CircularProgressIndicator(color = accent.primary, strokeWidth = 3.dp)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = error ?: "未找到详情，按返回键回到上一页",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton(text = "重试", onClick = onRetry)
                        GhostButton(text = "返回", onClick = onBack)
                    }
                }
            }
        }
        return
    }

    val item = detail.item
    val groups = detail.playGroups.ifEmpty { listOf("默认线路") }
    var groupIndex by remember(detail) { mutableIntStateOf(0) }
    var posterFailed by remember(item.poster) { mutableStateOf(false) }
    val selectedGroup = groups.getOrElse(groupIndex) { groups.first() }
    val groupEpisodes = detail.episodes.filter { it.group == selectedGroup }.ifEmpty { detail.episodes }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 44.dp, end = 44.dp, bottom = 60.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .width(232.dp)
                    .height(348.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF0F1626)),
            ) {
                if (item.poster.isNullOrBlank() || posterFailed) {
                    PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
                } else {
                    AsyncImage(
                        model = item.poster,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onError = { posterFailed = true },
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xCC05060A)),
                        ),
                )
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(accent.gradient()),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(item.siteName, color = accent.primary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.name,
                    color = BlinkText,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = listOfNotNull(item.typeName, item.year, item.area, item.score?.let { "评分 $it" })
                        .joinToString("  ·  ")
                        .ifBlank { item.remarks.orEmpty() },
                    color = BlinkMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(text = "▶  播放") {
                        if (groupEpisodes.isNotEmpty()) {
                            onPlay(detail.episodes, detail.episodes.indexOf(groupEpisodes.first()))
                        }
                    }
                    GhostButton(text = if (isFavorite) "已收藏" else "收藏", onClick = onToggleFavorite)
                    GhostButton(text = "换源", onClick = onFindSources)
                    GhostButton(text = "返回", onClick = onBack)
                }
                Spacer(Modifier.height(22.dp))
                if (!detail.director.isNullOrBlank()) {
                    Text("导演：${detail.director}", color = BlinkMuted, fontSize = 12.sp)
                }
                if (!detail.actors.isNullOrBlank()) {
                    Text("主演：${detail.actors}", color = BlinkMuted, fontSize = 12.sp, maxLines = 2)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = detail.content.orEmpty().ifBlank { "暂无简介" },
                    color = BlinkText.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sourceSearching || sourceCandidates.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text("其他站点", color = BlinkText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    if (sourceSearching) {
                        Text("正在查找同名内容…", color = BlinkMuted, fontSize = 12.sp)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            sourceCandidates.forEach { candidate ->
                                SourceCandidateChip(candidate) { onSwitchSource(candidate) }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(30.dp))
        Text("播放列表", color = BlinkText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            groups.forEachIndexed { index, name ->
                GroupChip(name = name, selected = index == groupIndex) { groupIndex = index }
            }
        }
        Spacer(Modifier.height(18.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            groupEpisodes.forEach { episode ->
                EpisodeChip(episode.name) {
                    onPlay(detail.episodes, detail.episodes.indexOf(episode))
                }
            }
        }
    }
}

@Composable
private fun SourceCandidateChip(item: MediaItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (focused) accent.primary else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(14.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = listOfNotNull(item.siteName, item.remarks).joinToString(" · "),
            color = if (focused) accent.primary else BlinkText,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun GroupChip(name: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> Color.White.copy(alpha = 0.18f)
                    selected -> accent.primary.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.06f)
                },
            )
            .border(
                1.dp,
                if (selected || focused) accent.primary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(18.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(name, color = if (selected || focused) accent.primary else BlinkMuted, fontSize = 13.sp)
    }
}

@Composable
private fun EpisodeChip(name: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (focused) accent.primary else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(12.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(name, color = if (focused) accent.primary else BlinkText, fontSize = 13.sp)
    }
}
