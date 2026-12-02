package com.blinkbox.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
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
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay

private val HERO_HEIGHT = 290.dp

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
    hazeState: HazeState,
    glassStrength: Float,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val heroItems = state.home.sections
        .flatMap { it.items }
        .distinctBy { "${it.siteKey}:${it.id}" }
        .take(10)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 64.dp),
    ) {
        item {
            HeroBanner(
                items = heroItems,
                siteName = state.home.siteName.ifBlank { state.currentSite?.name.orEmpty() },
                sites = state.sites,
                currentSiteKey = state.currentSiteKey,
                loading = state.homeLoading,
                onOpenDetail = onOpenDetail,
                onSelectSite = onSelectSite,
                onRefresh = onRefresh,
                onOpenSearch = onOpenSearch,
                onOpenLive = onOpenLive,
                hazeState = hazeState,
                glassStrength = glassStrength,
            )
        }

        val continueList = state.history
            .filter { it.progress in 0.02f..0.95f && it.durationMs > 0L }
            .take(6)

        if (continueList.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "继续观看",
                        color = BlinkText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            item {
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(continueList, key = { "${it.siteKey}:${it.id}" }) { entry ->
                        ContinueCard(entry = entry, onClick = { onResume(entry) })
                    }
                }
            }
        }

        if (state.home.categories.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 14.dp)) {
                    Text(
                        text = "全部分类",
                        color = BlinkText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { CategoryChip(text = "主页", selected = true, filled = true) {} }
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
                Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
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
                            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = section.title,
                            color = BlinkText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "共 ${section.items.size} 部",
                            color = BlinkMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                item {
                    val rows = (section.items.size + 2) / 3
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(rows) { rowIdx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                repeat(3) { colIdx ->
                                    val idx = rowIdx * 3 + colIdx
                                    if (idx < section.items.size) {
                                        MediaCard(
                                            item = section.items[idx],
                                            modifier = Modifier.weight(1f),
                                            onClick = { onOpenDetail(section.items[idx]) },
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!state.homeLoading && state.home.isEmpty && state.homeError == null) {
            item {
                Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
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
    items: List<MediaItem>,
    siteName: String,
    sites: List<com.blinkbox.tv.model.SiteConfig>,
    currentSiteKey: String,
    loading: Boolean,
    onOpenDetail: (MediaItem) -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLive: () -> Unit,
    hazeState: HazeState,
    glassStrength: Float,
) {
    val accent = LocalAccent.current
    val pagerState = rememberPagerState(pageCount = { (if (items.isEmpty()) 1 else items.size).coerceAtLeast(1) })
    val currentPage = pagerState.currentPage

    // 自动轮播：每 4 秒切下一张，用户滑动时暂停
    LaunchedEffect(pagerState, items.size) {
        if (items.size <= 1) return@LaunchedEffect
        var lastScroll = 0L
        while (true) {
            delay(4000)
            if (pagerState.isScrollInProgress) { lastScroll = System.currentTimeMillis(); continue }
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next, animationSpec = tween(600))
        }
    }

    // 当前页 item + 主色
    val currentItem = items.getOrNull(currentPage)
    val heroColor = currentItem?.artSeed?.heroColor() ?: LocalAccent.current.primary

    Box(
        Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .background(Color(0xFF1A130E)),
    ) {
        // ── Pager：每页一张海报，撑满整个 Hero ──
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = items.isNotEmpty(),
        ) { page ->
            val item = items.getOrNull(page)
            var posterFailed by remember(item?.poster) { mutableStateOf(false) }
            if (item == null) {
                PosterArt(seed = page, modifier = Modifier.fillMaxSize(), label = siteName)
            } else if (item.poster.isNullOrBlank() || posterFailed) {
                PosterArt(seed = item.artSeed, modifier = Modifier.fillMaxSize(), label = item.name)
            } else {
                AsyncImage(
                    model = item.poster,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { posterFailed = false },
                    onError = { posterFailed = true },
                )
            }
        }

        // ── 底部同色渐变：从透明 → heroColor 深底，让海报向下延伸连为一体 ──
        // 关键点：不再分两个颜色（海报色 vs 底色），而是**从海报本身 heroColor 渐变加深**
        Box(
            Modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT * 0.72f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.35f to heroColor.copy(alpha = 0.22f),
                        0.7f to heroColor.copy(alpha = 0.55f),
                        1f to heroColor.copy(alpha = 0.92f),
                    ),
                ),
        )

        // 顶部深色遮罩（确保顶部栏可辨识）
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Transparent,
                    ),
                ),
        )

        // 顶部栏（悬浮在 Pager 之上）
        HomeTopBar(
            siteName = siteName,
            sites = sites,
            currentKey = currentSiteKey,
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onOpenSearch,
            overHero = true,
            hazeState = hazeState,
            glassStrength = glassStrength,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // ── 底部：标题 + 元信息 + CTA ──
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, end = 18.dp, bottom = 20.dp)
                .clickable(enabled = currentItem != null) { currentItem?.let(onOpenDetail) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val target = currentItem

            Text(
                text = target?.name?.takeIf { it.isNotBlank() } ?: "欢迎回家",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                target?.typeName?.takeIf { it.isNotBlank() }?.let { HeroMetaChip(text = it) }
                target?.year?.takeIf { it.isNotBlank() }?.let { HeroMetaChip(text = it) }
                target?.remarks?.takeIf { it.isNotBlank() }?.let { HeroMetaChip(text = it) }
                HeroMetaChip(text = siteName)
            }

            Spacer(Modifier.height(2.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ▶ Play — 主 CTA：胶囊 + 按压 scale + glow 边框
                val playInteraction = remember { MutableInteractionSource() }
                val playPressed by playInteraction.collectIsPressedAsState()
                val playScale by animateFloatAsState(
                    targetValue = if (playPressed) 0.95f else 1f,
                    animationSpec = tween(140), label = "play",
                )
                Box(
                    Modifier
                        .scale(playScale)
                        .clip(RoundedCornerShape(24.dp))
                        .background(accent.primary)
                        .then(
                            if (playPressed) {
                                Modifier.border(
                                    1.5.dp,
                                    accent.primary.copy(alpha = 0.7f),
                                    RoundedCornerShape(24.dp),
                                )
                            } else Modifier
                        )
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            enabled = currentItem != null,
                        ) { currentItem?.let(onOpenDetail) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("▶", color = Color(0xFF1A0F06), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("立即播放", color = Color(0xFF1A0F06), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // ⓘ 详情 / 直播 — ghost 胶囊 + 按压 scale
                val infoInteraction = remember { MutableInteractionSource() }
                val infoPressed by infoInteraction.collectIsPressedAsState()
                val infoScale by animateFloatAsState(
                    targetValue = if (infoPressed) 0.94f else 1f,
                    animationSpec = tween(140), label = "info",
                )
                val onAlt = target?.let { { onOpenDetail(it) } } ?: onOpenLive
                Box(
                    Modifier
                        .scale(infoScale)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (infoPressed) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.16f),
                        )
                        .clickable(interactionSource = infoInteraction, indication = null, onClick = onAlt)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("ⓘ", color = Color.White, fontSize = 14.sp)
                        Text(
                            if (target != null) "详情" else "看直播",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // ── 指示器小圆点 ──
        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items.forEachIndexed { idx, _ ->
                    val isSel = idx == currentPage
                    val indW by animateFloatAsState(
                        targetValue = if (isSel) 18f else 5f,
                        animationSpec = tween(300),
                        label = "ind",
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .width(indW.dp)
                            .height(5.dp)
                            .background(
                                if (isSel) Color.White else Color.White.copy(alpha = 0.35f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetaChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .border(0.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

internal fun Int.heroColor(): Color {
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
    val bg = when {
        filled -> accent.primary
        selected -> accent.primary.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = when {
                filled -> Color(0xFF1B0E05)
                selected -> accent.primary
                else -> BlinkText.copy(alpha = 0.78f)
            },
            fontSize = 13.sp,
            fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun HeroButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(140), label = "heroBtn",
    )
    Box(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(24.dp))
            .background(
                when {
                    filled -> accent.primary
                    pressed -> Color.White.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.12f)
                },
            )
            .then(
                if (filled && pressed) {
                    Modifier.border(1.5.dp, accent.primary.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                } else Modifier
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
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
private fun ContinueCard(entry: HistoryEntry, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "contScale",
    )
    Column(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (pressed) accent.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(14.dp),
            )
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            if (!entry.poster.isNullOrBlank()) {
                var posterFailed by remember(entry.poster) { mutableStateOf(false) }
                if (!posterFailed) {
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
            } else {
                PosterArt(seed = entry.artSeed, label = entry.name, modifier = Modifier.fillMaxSize())
            }
            // 进度条（更粗 + 渐变色）
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(entry.progress.coerceIn(0f, 1f))
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(accent.secondary, accent.primary),
                            ),
                        ),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.name,
            color = BlinkText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = entry.episodeName.ifBlank { "继续播放" },
            color = BlinkMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
