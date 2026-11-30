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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.MediaRail
import com.blinkbox.tv.ui.components.focusGlow
import com.blinkbox.tv.ui.components.posterBrush
import com.blinkbox.tv.ui.theme.Ink
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun HomeScreen(
    state: AppUiState,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenCategory: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    if (state.booting) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = LocalAccent.current.primary)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item {
            HeroBanner(item = state.home?.banner, onOpen = { state.home?.banner?.let(onOpenDetail) })
        }
        item {
            QuickActions(
                onOpenCategory = onOpenCategory,
                onOpenSearch = onOpenSearch,
                onOpenLive = onOpenLive,
                onOpenLibrary = onOpenLibrary,
            )
        }
        if (state.history.isNotEmpty()) {
            item {
                MediaRail(
                    title = "继续观看",
                    items = state.history.take(10).map { it.toMediaItem() },
                    onItemClick = onOpenDetail,
                )
            }
        }
        items(state.home?.sections.orEmpty(), key = { it.title }) { section ->
            MediaRail(
                title = section.title,
                items = section.items,
                onItemClick = onOpenDetail,
            )
        }
        if (state.home?.sections.isNullOrEmpty()) {
            item {
                Text(
                    text = "暂无内容，可在设置中填写 TVBox 配置地址",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroBanner(item: MediaItem?, onOpen: () -> Unit) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .clip(shape)
            .background(if (item != null) posterBrush(item.artSeed) else Brush.linearGradient(listOf(Ink, accent.primary.copy(alpha = 0.25f))))
            .clickable(enabled = item != null, onClick = onOpen)
            .height(236.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 40.dp)
                    .size(132.dp)
                    .background(Color.White.copy(alpha = 0.10f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(56.dp),
                )
            }
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 32.dp)
                    .fillMaxWidth(0.62f),
            ) {
                Text(
                    text = "今日精选",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item?.name ?: "欢迎使用 BlinkBox",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = buildString {
                        append(item?.siteName ?: "毛玻璃影视聚合客户端")
                        item?.year?.let { append(" · ").append(it) }
                        item?.area?.let { append(" · ").append(it) }
                        item?.remarks?.let { append(" · ").append(it) }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.92f))
                        .clickable(enabled = item != null, onClick = onOpen)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "查看详情",
                        style = MaterialTheme.typography.labelLarge,
                        color = Ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActions(
    onOpenCategory: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        QuickAction("分类浏览", "按频道挑选", Icons.Rounded.GridView, onOpenCategory, Modifier.weight(1f))
        QuickAction("搜索片库", "多源聚合搜索", Icons.Rounded.Search, onOpenSearch, Modifier.weight(1f))
        QuickAction("电视直播", "频道与线路", Icons.Rounded.LiveTv, onOpenLive, Modifier.weight(1f))
        QuickAction("我的收藏", "收藏与历史", Icons.Rounded.FavoriteBorder, onOpenLibrary, Modifier.weight(1f))
    }
}

@Composable
private fun QuickAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .focusGlow(focused, accent.primary, shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .background(accent.primary.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.5f))
        }
    }
}
