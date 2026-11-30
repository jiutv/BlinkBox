package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.LoadingPane
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.PillButton
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.TagChip
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    state: AppUiState,
    accent: Color,
    onSiteSelected: (String) -> Unit,
    onCategory: (Category) -> Unit,
    onItem: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
    onRetry: () -> Unit,
) {
    val home = state.home
    if (state.loading || (state.homeLoading && home == null)) {
        LoadingPane("正在载入内容…")
        return
    }
    if (home == null) {
        MessagePane(
            title = "内容加载失败",
            subtitle = state.homeError ?: "请检查网络或配置源",
            actionText = "重新加载",
            onAction = onRetry,
        )
        return
    }
    if (home.isEmpty) {
        MessagePane(
            title = "这里还没有内容",
            subtitle = "当前站点没有返回影片，试试切换站点或更换配置源。",
            actionText = "重新加载",
            onAction = onRetry,
        )
        return
    }

    val sites = state.config?.sites.orEmpty().filter { it.isDemo || it.isWebApi }
    val heroFocus = remember { FocusRequester() }
    LaunchedEffect(home.siteKey) {
        delay(150)
        runCatching { heroFocus.requestFocus() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        if (sites.size > 1) {
            item("sites") {
                SiteRow(
                    sites = sites,
                    activeKey = state.activeSiteKey,
                    accent = accent,
                    onSelected = onSiteSelected,
                )
            }
        }
        item("hero") {
            home.banner?.let { banner ->
                HeroBanner(
                    item = banner,
                    accent = accent,
                    focusRequester = heroFocus,
                    onPlay = { onPlay(banner) },
                    onDetail = { onItem(banner) },
                )
            }
        }
        if (home.categories.isNotEmpty()) {
            item("categories") {
                CategoryRow(categories = home.categories, accent = accent, onClick = onCategory)
            }
        }
        items(home.sections, key = { it.title }) { section ->
            SectionRow(section = section, accent = accent, onItem = onItem)
        }
    }
}

@Composable
private fun SiteRow(
    sites: List<SiteConfig>,
    activeKey: String?,
    accent: Color,
    onSelected: (String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sites, key = { it.key }) { site ->
            TagChip(
                text = if (site.isDemo) "${site.name} · 内置" else site.name,
                selected = site.key == activeKey,
                accent = accent,
                onClick = { onSelected(site.key) },
            )
        }
    }
}

@Composable
private fun CategoryRow(
    categories: List<Category>,
    accent: Color,
    onClick: (Category) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories, key = { it.id }) { category ->
            TagChip(
                text = category.name,
                selected = false,
                accent = accent,
                onClick = { onClick(category) },
            )
        }
    }
}

@Composable
private fun HeroBanner(
    item: MediaItem,
    accent: Color,
    focusRequester: FocusRequester,
    onPlay: () -> Unit,
    onDetail: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 6.dp)
            .height(350.dp)
            .clip(RoundedCornerShape(30.dp)),
    ) {
        PosterArt(item = item, modifier = Modifier.fillMaxSize(), corner = 30.dp)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xF205060A),
                            Color(0xC805060A),
                            Color(0x3305060A),
                        )
                    )
                )
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xE605060A))
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 38.dp, vertical = 32.dp),
        ) {
            Text(
                text = item.name,
                color = Color.White,
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = listOfNotNull(item.remarks, item.year, item.area, item.typeName)
                        .joinToString("  ·  "),
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 13.sp,
                )
                if (!item.score.isNullOrBlank()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "★ ${item.score}",
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(
                    text = "立即播放",
                    onClick = onPlay,
                    accent = accent,
                    primary = true,
                    icon = Icons.Rounded.PlayArrow,
                    focusRequester = focusRequester,
                )
                PillButton(
                    text = "查看详情",
                    onClick = onDetail,
                    accent = accent,
                    primary = false,
                )
            }
        }
    }
}

@Composable
private fun SectionRow(
    section: FeedSection,
    accent: Color,
    onItem: (MediaItem) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.padding(start = 40.dp, end = 40.dp, top = 28.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = 4.dp, height = 18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = section.title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(section.items, key = { it.siteKey + "#" + it.id }) { item ->
                MediaCard(
                    item = item,
                    accent = accent,
                    onClick = { onItem(item) },
                    modifier = Modifier.width(158.dp),
                )
            }
        }
    }
}
