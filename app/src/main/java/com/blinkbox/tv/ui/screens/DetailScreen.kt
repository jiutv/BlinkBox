package com.blinkbox.tv.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.GlassPanel
import com.blinkbox.tv.ui.components.LoadingPane
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.PillButton
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.TagChip
import kotlinx.coroutines.delay

@Composable
fun DetailScreen(
    state: AppUiState,
    accent: Color,
    onPlay: (Episode) -> Unit,
    onSelectGroup: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
) {
    val detail = state.detail
    when {
        state.detailLoading -> LoadingPane("正在获取详情…")
        detail == null -> MessagePane(
            title = "详情加载失败",
            subtitle = state.detailError ?: "请稍后重试",
            actionText = "重试",
            onAction = onRetry,
        )
        else -> DetailContent(
            detail = detail,
            selectedGroup = state.selectedGroup,
            isFavorite = state.favorites.any {
                it.siteKey == detail.item.siteKey && it.id == detail.item.id
            },
            resolving = state.playResolving,
            accent = accent,
            onPlay = onPlay,
            onSelectGroup = onSelectGroup,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

@Composable
private fun DetailContent(
    detail: MediaDetail,
    selectedGroup: Int,
    isFavorite: Boolean,
    resolving: String?,
    accent: Color,
    onPlay: (Episode) -> Unit,
    onSelectGroup: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val item = detail.item
    val groups = detail.playGroups.ifEmpty { listOf("默认线路") }
    val activeGroup = groups.getOrNull(selectedGroup) ?: groups.first()
    val episodes = detail.episodes.filter { it.group == activeGroup }
        .ifEmpty { detail.episodes }

    val playFocus = remember { FocusRequester() }
    LaunchedEffect(detail.item.id) {
        delay(150)
        runCatching { playFocus.requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, bottom = 56.dp),
    ) {
        Row {
            PosterArt(
                item = item,
                modifier = Modifier
                    .width(250.dp)
                    .aspectRatio(2f / 3f),
                corner = 24.dp,
            )
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 48.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = listOfNotNull(
                        item.year,
                        item.area,
                        item.typeName,
                        item.remarks,
                        item.score?.let { "评分 $it" },
                    ).joinToString("  ·  "),
                    color = accent.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(14.dp))
                if (!detail.director.isNullOrBlank()) {
                    Text(
                        text = "导演：${detail.director}",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (!detail.actors.isNullOrBlank()) {
                    Text(
                        text = "主演：${detail.actors}",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (!detail.content.isNullOrBlank()) {
                    Text(
                        text = detail.content,
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = 14.sp,
                        lineHeight = 23.sp,
                        maxLines = 6,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val first = episodes.firstOrNull()
                    if (first != null) {
                        PillButton(
                            text = "播放 ${first.name}",
                            onClick = { onPlay(first) },
                            accent = accent,
                            primary = true,
                            icon = Icons.Rounded.PlayArrow,
                            focusRequester = playFocus,
                        )
                    }
                    PillButton(
                        text = if (isFavorite) "已收藏" else "加入收藏",
                        onClick = onToggleFavorite,
                        accent = accent,
                        primary = false,
                        icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    )
                }
                if (resolving != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .width(16.dp)
                                .height(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在解析 $resolving …",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "选集",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "${detail.episodes.size} 个播放地址",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 12.sp,
            )
        }

        if (groups.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it }) { group ->
                    TagChip(
                        text = group,
                        selected = group == activeGroup,
                        accent = accent,
                        onClick = { onSelectGroup(groups.indexOf(group)) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (episodes.isEmpty()) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            ) {
                Text(
                    text = "当前线路没有可用地址",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 13.sp,
                )
            }
        } else {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    episodes.chunked(8).forEach { rowEpisodes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowEpisodes.forEach { episode ->
                                TagChip(
                                    text = episode.name,
                                    selected = false,
                                    accent = accent,
                                    onClick = { onPlay(episode) },
                                    modifier = Modifier.width(112.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
