package com.blinkbox.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.blinkbox.tv.data.CatchupResolver
import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.ui.components.SectionHeader
import com.blinkbox.tv.ui.theme.BlinkTheme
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
    onPlayCatchup: (LiveGroup, LiveChannel, EpgProgram) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFavorites by remember { mutableStateOf(false) }
    var epgTarget by remember { mutableStateOf<Pair<LiveGroup, LiveChannel>?>(null) }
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
        // ✅ TV 大边距 44dp → 手机标准 16dp
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text("电视直播", color = BlinkTheme.colors.text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "来自当前配置的直播列表，支持 M3U / TXT 与 XMLTV 节目单",
                    color = BlinkTheme.colors.muted,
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
                    Text("正在加载直播源…", color = BlinkTheme.colors.muted, fontSize = 13.sp)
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
                        color = BlinkTheme.colors.muted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        visible.forEach { group ->
            item { SectionHeader(title = group.name, subtitle = "${group.channels.size} 个频道") }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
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
                            onShowEpg = { epgTarget = group to channel },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    epgTarget?.let { (group, channel) ->
        EpgDialog(
            group = group,
            channel = channel,
            programs = programs[channelKey(channel)].orEmpty(),
            now = now,
            onDismiss = { epgTarget = null },
            onPlayLive = {
                epgTarget = null
                onPlay(channel)
            },
            onPlayCatchup = { program ->
                epgTarget = null
                onPlayCatchup(group, channel, program)
            },
        )
    }
}

@Composable
private fun LiveFilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(140), label = "liveF",
    )
    Box(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            // ✅ 修了 bug：selected || false → selected
            .background(if (selected) accent.primary.copy(alpha = 0.22f) else BlinkTheme.colors.card)
            .border(
                1.dp,
                if (selected) accent.primary.copy(alpha = 0.65f) else BlinkTheme.colors.line.copy(alpha = 0.1f),
                RoundedCornerShape(18.dp),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkTheme.colors.muted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ChannelCard(
    channel: LiveChannel,
    program: EpgProgram?,
    now: Long,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    onShowEpg: () -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(140), label = "chCard",
    )
    // ✅ 去掉 width(210.dp) 固定 TV 宽 → Fluid 自适应 FlowRow
    Column(
        Modifier
            .scale(scale)
            .width(155.dp)  // 手机合适尺寸，FlowRow 自动排
            .clip(RoundedCornerShape(16.dp))
            .background(BlinkTheme.colors.card)
            .border(
                1.dp,
                if (pressed) accent.primary.copy(alpha = 0.45f) else BlinkTheme.colors.line.copy(alpha = 0.08f),
                RoundedCornerShape(16.dp),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF16213A).copy(alpha = 0.9f),
                            accent.primary.copy(alpha = 0.22f),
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
                color = if (favorite) Color(0xFFFFC857) else BlinkTheme.colors.muted.copy(alpha = 0.75f),
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clickable(onClick = onToggleFavorite)
                    .padding(4.dp),
            )
            // LIVE 小红点（有节目时）
            if (program != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFFF5C7A))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
            // 节目单入口：卡片点击仍是直接看直播
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(onClick = onShowEpg)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("节目单", color = Color.White, fontSize = 9.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (program != null) Color(0xFFFF5C7A) else BlinkTheme.colors.muted),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = channel.name,
                color = BlinkTheme.colors.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (program != null) {
            Text(
                text = "${formatClock(program.startMs)}  ${program.title}",
                color = BlinkTheme.colors.text.copy(alpha = 0.82f),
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
                    .background(BlinkTheme.colors.line.copy(alpha = 0.12f)),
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
                color = BlinkTheme.colors.muted,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun EpgDialog(
    group: LiveGroup,
    channel: LiveChannel,
    programs: List<EpgProgram>,
    now: Long,
    onDismiss: () -> Unit,
    onPlayLive: () -> Unit,
    onPlayCatchup: (EpgProgram) -> Unit,
) {
    val colors = BlinkTheme.colors
    val canCatchup = remember(channel, group) { CatchupResolver.canCatchup(channel, group) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        color = colors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(now)) + " 节目单",
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
                Text(
                    text = "关闭",
                    color = colors.muted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (programs.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                    Text("暂无节目单", color = colors.muted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(programs) { program ->
                        EpgRow(
                            program = program,
                            now = now,
                            canCatchup = canCatchup,
                            onPlayLive = onPlayLive,
                            onPlayCatchup = { onPlayCatchup(program) },
                        )
                    }
                }
            }
            if (!canCatchup) {
                Text(
                    text = "当前频道未配置回看，仅可观看直播",
                    color = colors.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun EpgRow(
    program: EpgProgram,
    now: Long,
    canCatchup: Boolean,
    onPlayLive: () -> Unit,
    onPlayCatchup: () -> Unit,
) {
    val colors = BlinkTheme.colors
    val accent = LocalAccent.current
    val isLive = program.isLive(now)
    val isPast = now >= program.endMs
    val enabled = isLive || (isPast && canCatchup)
    val label = when {
        isLive -> "直播中"
        isPast -> if (canCatchup) "回看" else "已结束"
        else -> "未开始"
    }
    val labelColor = when {
        isLive -> Color(0xFFFF5C7A)
        isPast && canCatchup -> accent.primary
        else -> colors.muted
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isLive) accent.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = enabled) {
                if (isLive) onPlayLive() else onPlayCatchup()
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${formatClock(program.startMs)}-${formatClock(program.endMs)}",
            color = if (enabled) colors.text.copy(alpha = 0.85f) else colors.muted,
            fontSize = 11.sp,
            modifier = Modifier.width(88.dp),
        )
        Text(
            text = program.title,
            color = if (enabled) colors.text else colors.muted,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = label, color = labelColor, fontSize = 11.sp)
    }
}

private fun channelKey(channel: LiveChannel): String =
    channel.tvgId?.takeIf { it.isNotBlank() }
        ?: channel.tvgName?.takeIf { it.isNotBlank() }
        ?: channel.name

private fun formatClock(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
