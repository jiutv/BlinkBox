package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.ui.components.SectionHeader
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveScreen(
    groups: List<LiveGroup>,
    programs: Map<String, List<EpgProgram>>,
    favorites: Set<String>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onToggleFavorite: (LiveChannel) -> Unit,
    onPlay: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFavorites by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val visible = groups.mapNotNull { group ->
        val channels = if (showFavorites) {
            group.channels.filter { channel -> channelKey(channel) in favorites }
        } else {
            group.channels
        }
        if (channels.isEmpty()) null else group.copy(channels = channels)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 8.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text("电视直播", color = BlinkText, fontSize = 28.sp)
                Text(
                    text = "来自当前配置的直播列表，支持 M3U / TXT 与 XMLTV 节目单",
                    color = BlinkMuted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiveFilterChip("全部", !showFavorites) { showFavorites = false }
                    LiveFilterChip("收藏 ${favorites.size}", showFavorites) { showFavorites = true }
                }
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                    Text("正在加载直播源…", color = BlinkMuted, fontSize = 13.sp)
                }
            }
        }
        if (error != null && !loading) {
            item {
                Column(Modifier.fillMaxWidth()) {
                    Text("直播加载失败：$error", color = Color(0xFFFF8A80), fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    GhostButton(text = "重新加载") { onRetry() }
                }
            }
        }
        if (visible.isEmpty() && !loading && error == null) {
            item {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (showFavorites) "还没有收藏频道" else "配置接口后，这里会显示直播频道",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        visible.forEach { group ->
            item { SectionHeader(title = group.name, subtitle = "${group.channels.size} 个频道") }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    group.channels.forEach { channel ->
                        val key = channelKey(channel)
                        val current = programs[key]?.firstOrNull { it.isLive(now) }
                        ChannelCard(
                            channel = channel,
                            program = current,
                            now = now,
                            favorite = key in favorites,
                            onToggleFavorite = { onToggleFavorite(channel) },
                            onClick = { onPlay(channel) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun LiveFilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Text(
        text = text,
        color = if (selected || focused) accent.primary else BlinkMuted,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (selected) 0.12f else 0.05f))
            .border(
                1.dp,
                if (selected || focused) accent.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(50),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun ChannelCard(
    channel: LiveChannel,
    program: EpgProgram?,
    now: Long,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Column(
        Modifier
            .width(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = if (focused) 0.12f else 0.05f))
            .border(
                1.dp,
                if (focused) accent.primary else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(16.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF16213A).copy(alpha = 0.9f),
                            accent.primary.copy(alpha = 0.16f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = channel.name.take(2),
                color = accent.primary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (favorite) "★" else "☆",
                color = if (favorite) Color(0xFFFFC857) else Color.White.copy(alpha = 0.6f),
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clickable(onClick = onToggleFavorite)
                    .padding(4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (program != null) Color(0xFFFF5C7A) else BlinkMuted),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = channel.name,
                color = if (focused) accent.primary else BlinkText,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (program != null) {
            Text(
                text = "${formatClock(program.startMs)}  ${program.title}",
                color = BlinkText.copy(alpha = 0.82f),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(program.progress(now))
                        .height(2.dp)
                        .background(accent.primary),
                )
            }
        } else {
            Text(
                text = channel.group,
                color = BlinkMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun channelKey(channel: LiveChannel): String =
    channel.tvgId?.takeIf { it.isNotBlank() }
        ?: channel.tvgName?.takeIf { it.isNotBlank() }
        ?: channel.name

private fun formatClock(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
