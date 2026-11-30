package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.SectionHeader
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun HomeScreen(
    state: UiState,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenCategory: (String, String) -> Unit,
    onOpenLive: () -> Unit,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val firstButton = remember { FocusRequester() }
    val banner = state.home.banner ?: state.home.sections.firstOrNull()?.items?.firstOrNull()

    LaunchedEffect(banner?.id) {
        runCatching { firstButton.requestFocus() }
    }

    Box(modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 8.dp, bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                HeroBanner(
                    item = banner,
                    siteName = state.home.siteName,
                    loading = state.homeLoading,
                    playFocus = firstButton,
                    onPlay = { banner?.let(onOpenDetail) },
                    onRefresh = onRefresh,
                    onOpenLive = onOpenLive,
                )
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("内容源", color = BlinkMuted, fontSize = 13.sp)
                    state.sites.forEach { site ->
                        SiteChip(
                            name = site.name,
                            selected = site.key == state.currentSiteKey,
                            onClick = { onSelectSite(site.key) },
                        )
                    }
                }
            }

            if (state.homeLoading) {
                item {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accent.primary, strokeWidth = 3.dp)
                    }
                }
            }

            state.home.sections.forEach { section ->
                if (section.items.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = section.title,
                            subtitle = "${section.items.size} 部",
                            trailing = {
                                FocusText("查看全部") {
                                    onOpenCategory(section.title, section.title)
                                }
                            },
                        )
                    }
                    item {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(vertical = 6.dp),
                        ) {
                            items(section.items, key = { it.siteKey + it.id }) { item ->
                                MediaCard(item = item, onClick = { onOpenDetail(item) })
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun HeroBanner(
    item: MediaItem?,
    siteName: String,
    loading: Boolean,
    playFocus: FocusRequester,
    onPlay: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLive: () -> Unit,
) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(300.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF0C1220)),
    ) {
        if (item != null) {
            PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xF205060A), Color(0xC705060A), Color(0x5505060A)),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 40.dp)
                .width(620.dp),
        ) {
            Text(
                text = "BLINKBOX · $siteName",
                color = accent.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = item?.name ?: "欢迎使用 BlinkBox",
                color = BlinkText,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = item?.let {
                    listOfNotNull(it.typeName, it.year, it.area, it.remarks).joinToString(" · ")
                } ?: "配置一个 TVBox 接口，或直接用内置演示源体验完整流程。",
                color = BlinkMuted,
                fontSize = 14.sp,
                maxLines = 2,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton(
                    text = if (loading) "加载中…" else "立即播放",
                    modifier = Modifier.focusRequester(playFocus),
                    onClick = onPlay,
                )
                GhostButton(text = "刷新首页", onClick = onRefresh)
                GhostButton(text = "电视直播", onClick = onOpenLive)
            }
        }
    }
}

@Composable
private fun SiteChip(name: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> Color.White.copy(alpha = 0.17f)
                    selected -> accent.primary.copy(alpha = 0.18f)
                    else -> Color.White.copy(alpha = 0.05f)
                },
            )
            .border(
                1.dp,
                if (selected || focused) accent.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(18.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = name,
            color = if (selected || focused) accent.primary else BlinkMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (focused) accent.primary else Color.White.copy(alpha = 0.92f))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 26.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            color = Color(0xFF06080E),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (focused) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f))
            .border(1.dp, if (focused) accent.primary else Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 22.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            color = if (focused) accent.primary else BlinkText,
            fontSize = 14.sp,
        )
    }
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
