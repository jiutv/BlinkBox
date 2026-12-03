package com.blinkbox.tv.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.CategoryPage
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.HomeTopBar
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.formatRating
import com.blinkbox.tv.ui.components.pageTintOf
import com.blinkbox.tv.ui.components.rememberImageModel
import com.blinkbox.tv.ui.components.rememberPosterSeed
import com.blinkbox.tv.ui.theme.BlinkInk
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay

// 参考 AVBox HeroSpotlight：按屏幕高度取比例，夹在合理区间
private fun heroHeight(screenHeightDp: Int): Dp =
    (screenHeightDp * 0.54f).dp.coerceIn(320.dp, 520.dp)

/** 首页内的频道：主页 或 某个分类。分类不再单独成页，只在首页内切换。 */
sealed interface HomeChannel {
    data object Main : HomeChannel
    data class Category(val typeId: String, val title: String) : HomeChannel
}

@Composable
fun HomeScreen(
    state: UiState,
    channel: HomeChannel,
    onChannelChange: (HomeChannel) -> Unit,
    loadCategoryPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenLive: () -> Unit,
    onOpenSearch: () -> Unit,
    onResume: (HistoryEntry) -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenConfig: () -> Unit,
    hazeState: HazeState,
    glassStrength: Float,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    // typeId -> 分页状态，切回主页再进分类时保留数据和滚动位置
    val pagers = remember { HashMap<String, CategoryPager>() }

    // ── 完全未配置接口：用专门的空状态替代 Hero 占位 + 报错文字 ──
    val configMissing = state.sites.isEmpty() && state.settings.configUrl.isBlank()
    if (configMissing && state.homeError != null && !state.homeLoading) {
        EmptySourceState(
            onOpenConfig = onOpenConfig,
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onOpenSearch,
            hazeState = hazeState,
            glassStrength = glassStrength,
            modifier = modifier,
        )
        return
    }

    val heroItems = state.home.sections
        .flatMap { it.items }
        .distinctBy { "${it.siteKey}:${it.id}" }
        .take(10)

    // ── 页面底色跟随海报主色（参考 TVBox 首页 heroSeed 做法）──
    // Hero 用透明度渐隐融进这层底色，整页同一色系，不会再出现"上图下黑"的硬分界。
    var heroSeed by remember { mutableStateOf<Color?>(null) }
    val tintTarget = heroSeed?.let { pageTintOf(it) } ?: BlinkInk
    val pageBg by animateColorAsState(tintTarget, animationSpec = tween(420), label = "home-tint")
    val hasWallpaper = state.settings.wallpaper.isNotBlank()

    Box(
        modifier
            .fillMaxSize()
            .background(if (hasWallpaper) Color.Transparent else pageBg),
    ) {
    if (channel is HomeChannel.Category) {
        CategoryChannel(
            channel = channel,
            categories = state.home.categories,
            onSelect = onChannelChange,
            siteName = state.home.siteName.ifBlank { state.currentSite?.name.orEmpty() },
            sites = state.sites,
            currentSiteKey = state.currentSiteKey,
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onOpenSearch,
            hazeState = hazeState,
            glassStrength = glassStrength,
            pagers = pagers,
            loadPage = loadCategoryPage,
            onOpenDetail = onOpenDetail,
        )
    } else {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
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
                onHeroTint = { heroSeed = it },
            )
        }

        val knownSiteKeys = state.sites.map { it.key }.toSet()
        val continueList = state.history
            .filter {
                // 看完的、或所属站点已不存在的记录不再出现在“继续观看”
                !it.finished && it.durationMs > 0L &&
                    (knownSiteKeys.isEmpty() || it.siteKey in knownSiteKeys)
            }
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
                        fontSize = 18.sp,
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
                        fontSize = 18.sp,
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
                                onChannelChange(HomeChannel.Category(category.id, category.name))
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
                            fontSize = 18.sp,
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
    }
}

// ── 首页内嵌的分类频道：常驻标签栏 + 分页网格，无返回按钮 ──
@Composable
private fun CategoryChannel(
    channel: HomeChannel.Category,
    categories: List<Category>,
    onSelect: (HomeChannel) -> Unit,
    siteName: String,
    sites: List<com.blinkbox.tv.model.SiteConfig>,
    currentSiteKey: String,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    hazeState: HazeState,
    glassStrength: Float,
    pagers: MutableMap<String, CategoryPager>,
    loadPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
    onOpenDetail: (MediaItem) -> Unit,
) {
    // 分类筛选来自首页接口，分类页接口通常不重复返回
    val initialFilters = categories.firstOrNull { it.id == channel.typeId }?.filters.orEmpty()
    // 同一个片源下按 typeId 复用分页状态；换片源后 typeId 含义可能变化，分开缓存
    val pager = pagers.getOrPut("$currentSiteKey:${channel.typeId}") {
        CategoryPager(channel.typeId, loadPage, initialFilters)
    }
    Column(Modifier.fillMaxSize()) {
        HomeTopBar(
            siteName = siteName,
            sites = sites,
            currentKey = currentSiteKey,
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onSearch,
            overHero = false,
            hazeState = hazeState,
            glassStrength = glassStrength,
        )
        CategoryTabBar(
            categories = categories,
            currentId = channel.typeId,
            onSelect = onSelect,
        )
        CategoryFeed(
            pager = pager,
            onOpenDetail = onOpenDetail,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CategoryTabBar(
    categories: List<Category>,
    currentId: String,
    onSelect: (HomeChannel) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            CategoryTab(text = "主页", selected = false) { onSelect(HomeChannel.Main) }
        }
        items(categories, key = { it.id }) { category ->
            CategoryTab(
                text = category.name,
                selected = category.id == currentId,
            ) {
                onSelect(HomeChannel.Category(category.id, category.name))
            }
        }
    }
}

@Composable
private fun CategoryTab(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkText.copy(alpha = 0.72f),
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(22.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (selected) accent.primary else Color.Transparent),
        )
    }
}

// ── 未配置接口空状态：参考 AVBox，居中图标 + 标题 + 主操作按钮 ──
@Composable
private fun EmptySourceState(
    onOpenConfig: () -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    hazeState: HazeState,
    glassStrength: Float,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Box(modifier.fillMaxSize()) {
        HomeTopBar(
            siteName = "尚未配置",
            sites = emptyList(),
            currentKey = "",
            onSelectSite = onSelectSite,
            onRefresh = onRefresh,
            onSearch = onSearch,
            overHero = false,
            hazeState = hazeState,
            glassStrength = glassStrength,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .padding(bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(200.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accent.primary.copy(alpha = 0.16f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                Box(
                    Modifier
                        .size(118.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.primary.copy(alpha = 0.20f),
                                    accent.secondary.copy(alpha = 0.07f),
                                ),
                            ),
                        )
                        .border(1.dp, accent.primary.copy(alpha = 0.24f), RoundedCornerShape(40.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = accent.primary.copy(alpha = 0.92f),
                        modifier = Modifier.size(46.dp),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = "尚未配置接口",
                color = BlinkText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "添加订阅接口后，即可开始搜索与播放",
                color = BlinkMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            PrimaryButton(text = "去配置", onClick = onOpenConfig)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "支持 TVBox 格式的 JSON 接口",
                color = BlinkMuted.copy(alpha = 0.55f),
                fontSize = 10.sp,
            )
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
    onHeroTint: (Color?) -> Unit,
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

    // 当前页 item
    val currentItem = items.getOrNull(currentPage)

    // 把当前海报主色上报给页面，用同一色系作为整页底色
    val heroSeed = rememberPosterSeed(currentItem?.poster)
    LaunchedEffect(heroSeed) { onHeroTint(heroSeed) }

    val heroH = heroHeight(LocalConfiguration.current.screenHeightDp)

    Box(
        Modifier
            .fillMaxWidth()
            .height(heroH),
    ) {
        // ── Pager：每页一张海报，撑满整个 Hero，点击进入详情 ──
        // 底部用 DstIn 把海报自身的 alpha 渐隐到 0，露出页面底色，天然无缝。
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.45f to Color.White,
                            0.55f to Color.White.copy(alpha = 0.78f),
                            0.65f to Color.White.copy(alpha = 0.53f),
                            0.75f to Color.White.copy(alpha = 0.30f),
                            0.85f to Color.White.copy(alpha = 0.10f),
                            0.93f to Color.White.copy(alpha = 0.03f),
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            userScrollEnabled = items.isNotEmpty(),
        ) { page ->
            val item = items.getOrNull(page)
            var posterFailed by remember(item?.poster) { mutableStateOf(false) }
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(enabled = item != null) { item?.let(onOpenDetail) },
            ) {
                if (item == null) {
                    PosterArt(seed = page, modifier = Modifier.fillMaxSize(), label = siteName)
                } else if (item.poster.isNullOrBlank() || posterFailed) {
                    PosterArt(seed = item.artSeed, modifier = Modifier.fillMaxSize(), label = item.name)
                } else {
                    AsyncImage(
                        model = rememberImageModel(item.poster),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onSuccess = { posterFailed = false },
                        onError = { posterFailed = true },
                    )
                }
            }
        }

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

        // ── 标题 + 评分 + 指示器（参考 AVBox HeroSpotlight 底部居中排布） ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = currentItem?.name ?: siteName,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
            )
            val rating = currentItem?.score?.let { formatRating(it) }
            if (rating != null) {
                Text(
                    text = rating,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            if (items.size > 1) {
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { idx, _ ->
                        val isSel = idx == currentPage
                        val indW by animateFloatAsState(
                            targetValue = if (isSel) 18f else 6f,
                            animationSpec = tween(300),
                            label = "ind",
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .width(indW.dp)
                                .height(6.dp)
                                .background(
                                    if (isSel) Color.White else Color.White.copy(alpha = 0.38f),
                                ),
                        )
                    }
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
    // AVBox 风格：全圆角胶囊，浅色半透明底，不再整颗实心高亮
    val highlighted = filled || selected
    val bg = if (highlighted) {
        accent.primary.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.07f)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(
                1.dp,
                if (highlighted) accent.primary.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (highlighted) accent.primary else BlinkText.copy(alpha = 0.82f),
            fontSize = 12.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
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
                        model = rememberImageModel(entry.poster),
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
