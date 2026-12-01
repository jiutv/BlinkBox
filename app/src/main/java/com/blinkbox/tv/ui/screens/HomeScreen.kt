package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.HomeTopBar
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.theme.BlinkInk
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun HomeScreen(
    state: UiState,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenCategory: (String, String) -> Unit,
    onOpenLive: () -> Unit,
    onOpenSearch: () -> Unit,
    onResume: (HistoryEntry) -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val banner = state.home.banner ?: state.home.sections.firstOrNull()?.items?.firstOrNull()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeight = (screenHeight * 0.52f).coerceIn(340.dp, 520.dp)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        item {
            HeroBanner(
                item = banner,
                siteName = state.home.siteName.ifBlank { state.currentSite?.name.orEmpty() },
                sites = state.sites,
                currentSiteKey = state.currentSiteKey,
                loading = state.homeLoading,
                height = heroHeight,
                onOpenDetail = onOpenDetail,
                onSelectSite = onSelectSite,
                onRefresh = onRefresh,
                onOpenSearch = onOpenSearch,
                onOpenLive = onOpenLive,
            )
        }

        val continueList = state.history
            .filter { it.progress in 0.02f..0.95f && it.durationMs > 0L }
            .take(12)

        if (continueList.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "继续观看",
                        color = BlinkText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${continueList.size} 条", color = BlinkMuted, fontSize = 12.sp)
                }
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(continueList, key = { "${it.siteKey}:${it.id}" }) { entry ->
                        ContinueCard(entry = entry, onClick = { onResume(entry) })
                    }
                }
            }
        }

        if (state.home.categories.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 18.dp)) {
                    Text(
                        text = "全部分类",
                        color = BlinkText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            CategoryChip(text = "主页", selected = true, filled = true) {}
                        }
                        items(state.home.categories, key = { it.id }) { category ->
                            CategoryChip(text = category.name, selected = false) {
                                onOpenCategory(category.id, category.name)
                            }
                        }
                    }
                }
            }
        }

        if (state.homeLoading) {
            item {
                Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent.primary, strokeWidth = 3.dp)
                }
            }
        }

        if (state.homeError != null && !state.homeLoading) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "首页加载失败：${state.homeError}",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    GhostButton(text = "重试", onClick = onRefresh)
                }
            }
        }

        state.home.sections.forEach { section ->
            if (section.items.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = section.title,
                            color = BlinkText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "共 ${section.items.size} 部  ›",
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenCategory(section.title, section.title) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(section.items, key = { it.siteKey + it.id }) { item ->
                            MediaCard(item = item, onClick = { onOpenDetail(item) })
                        }
                    }
                }
            }
        }

        if (!state.homeLoading && state.home.isEmpty && state.homeError == null) {
            item {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "当前片源没有内容，试试切换片源或刷新",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroBanner(
    item: MediaItem?,
    siteName: String,
    sites: List<com.blinkbox.tv.model.SiteConfig>,
    currentSiteKey: String,
    loading: Boolean,
    height: androidx.compose.ui.unit.Dp,
    onOpenDetail: (MediaItem) -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLive: () -> Unit,
) {
    val accent = LocalAccent.current
    var bannerFailed by remember(item?.poster) { mutableStateOf(false) }
    val heroColor = item?.artSeed?.heroColor() ?: accent.primary

    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(Color(0xFF1A130E))
            .clickable(enabled = item != null) { item?.let(onOpenDetail) },
    ) {
        // 封面图层
        if (item != null) {
            if (item.poster.isNullOrBlank() || bannerFailed) {
                PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
            } else {
                AsyncImage(
                    model = item.poster,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { bannerFailed = false },
                    onError = { bannerFailed = true },
                )
            }
        }

        // 顶部半透黑蒙层 — 保证 TopBar 白色文字可读
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        1f to Color.Transparent,
                    ),
                ),
        )

        // 底部主色渐变 — 让封面图自然"流"到下方内容区
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.6f to heroColor.copy(alpha = 0.18f),
                        1f to heroColor.copy(alpha = 0.42f),
                    ),
                ),
        )

        // TopBar — 透明叠加在封面上，图标/文字保持默认颜色
        HomeTopBar(
            siteName = siteName,
            sites = sites,
            currentKey = currentSiteKey,
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onOpenSearch,
            overHero = true,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/** 从 artSeed 派生出一个"hero 氛围色" — 保证同一部图每次颜色一致。 */
private fun Int.heroColor(): Color {
    val palette = listOf(
        Color(0xFFD4A574), Color(0xFFA78BFA), Color(0xFF38BDF8),
        Color(0xFFF472B6), Color(0xFF4ADE80), Color(0xFFFB923C),
        Color(0xFF818CF8), Color(0xFFF87171), Color(0xFF22D3EE),
    )
    return palette[(this and 0x7fffffff) % palette.size]
}

@Composable
private fun CategoryChip(
    text: String,
    selected: Boolean,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val isActive = selected || focused
    val bg = when {
        filled -> accent.primary
        isActive -> accent.primary.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.05f)
    }
    val border = when {
        filled -> accent.primary.copy(alpha = 0.8f)
        isActive -> accent.primary.copy(alpha = 0.6f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 选中/聚焦时的左侧强调条
            if (isActive) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent.primary),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = when {
                    filled -> Color(0xFF1B0E05)
                    isActive -> accent.primary
                    else -> BlinkText.copy(alpha = 0.78f)
                },
                fontSize = 13.sp,
                fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun HeroButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(
                when {
                    filled -> if (focused) accent.secondary else accent.primary
                    focused -> Color.White.copy(alpha = 0.20f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        Text(
            text = text,
            color = if (filled) Color(0xFF1B0E05) else BlinkText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    HeroButton(text = text, filled = true, onClick = onClick)
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    HeroButton(text = text, filled = false, onClick = onClick)
}

@Composable
fun FocusText(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Text(
        text = text,
        color = if (focused) accent.primary else BlinkMuted,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun ContinueCard(entry: HistoryEntry, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var posterFailed by remember(entry.poster) { mutableStateOf(false) }
    val accent = LocalAccent.current
    Column(
        Modifier
            .width(180.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (focused) 0.12f else 0.05f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            if (!entry.poster.isNullOrBlank() && !posterFailed) {
                AsyncImage(
                    model = entry.poster,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onError = { posterFailed = true },
                )
            } else {
                PosterArt(seed = entry.artSeed, label = entry.name, modifier = Modifier.fillMaxSize())
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(entry.progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(accent.primary),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.name,
            color = if (focused) accent.primary else BlinkText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = entry.episodeName.ifBlank { "继续播放" },
            color = BlinkMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
