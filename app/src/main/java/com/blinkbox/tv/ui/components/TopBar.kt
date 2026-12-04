package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState

enum class NavTab(val label: String) {
    Home("首页"),
    Search("搜索"),
    Live("直播"),
    Library("记录"),
    Settings("我的"),
}

/** 首页顶部栏：站点胶囊 + 搜索胶囊 — 跟底部导航同风格。 */
@Composable
fun HomeTopBar(
    siteName: String,
    sites: List<SiteConfig>,
    currentKey: String,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    hazeState: HazeState,
    glassStrength: Float,
    modifier: Modifier = Modifier,
    overHero: Boolean = false,
) {
    val accent = LocalAccent.current
    val contentColor = if (overHero) Color.White else BlinkTheme.colors.text
    val mutedColor = if (overHero) Color.White.copy(alpha = 0.72f) else BlinkTheme.colors.muted
    var menuOpen by remember { mutableStateOf(false) }
    // 弹窗关闭后仍保留网格滚动位置，下次打开接着看
    val siteGridState = rememberLazyGridState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // ── 站点：与底部导航项相同的图标光晕 + 文本 ──
        Box {
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .glass(
                        hazeState = hazeState,
                        strength = (glassStrength + 0.15f).coerceAtMost(1f),
                        shape = RoundedCornerShape(24.dp),
                        borderAlpha = 0.16f,
                        accent = accent.primary,
                        dark = BlinkTheme.colors.isDark || overHero,
                    )
                    .clickable { menuOpen = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                // icon + radial 光晕底（跟底部导航选中项一样的效果）
                Box(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accent.primary.copy(alpha = 0.30f),
                                    accent.primary.copy(alpha = 0.10f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .padding(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = siteName,
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "选择片源",
                    tint = mutedColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            if (menuOpen) {
                SitePickerDialog(
                    sites = sites,
                    currentKey = currentKey,
                    gridState = siteGridState,
                    onSelect = { key ->
                        menuOpen = false
                        onSelectSite(key)
                    },
                    onRefresh = {
                        menuOpen = false
                        onRefresh()
                    },
                    onDismiss = { menuOpen = false },
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // ── 搜索：独立圆形按钮，与站点胶囊分开 ──
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .glass(
                    hazeState = hazeState,
                    strength = (glassStrength + 0.15f).coerceAtMost(1f),
                    shape = RoundedCornerShape(24.dp),
                    borderAlpha = 0.16f,
                    accent = accent.primary,
                    dark = BlinkTheme.colors.isDark || overHero,
                )
                .clickable(onClick = onSearch),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                BlinkTheme.colors.overlay.copy(alpha = 0.12f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .padding(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 站点选择：居中弹窗 + 两列网格，避免长列表贴着屏幕边缘滚动。 */
@Composable
private fun SitePickerDialog(
    sites: List<SiteConfig>,
    currentKey: String,
    gridState: LazyGridState,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = LocalAccent.current
    val colors = BlinkTheme.colors
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxGridHeight = (screenHeightDp * 0.46f).dp
    // 弹窗整体最大高度，避免小屏被系统栏挤压
    val maxDialogHeight = (screenHeightDp * 0.86f).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            // 点击空白处关闭
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                    .padding(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "切换站点",
                        color = colors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${sites.size} 个",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.height(14.dp))
                if (sites.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().height(96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "暂无可用站点", color = colors.muted, fontSize = 13.sp)
                    }
                } else {
                    // 网格整体限宽并居中，站点卡片宽度稳定在 112~176dp
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .widthIn(min = 240.dp, max = 360.dp)
                                .fillMaxWidth()
                                .heightIn(max = maxGridHeight),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(sites, key = { it.key }) { site ->
                                val selected = site.key == currentKey
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 112.dp, max = 176.dp)
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) accent.primary.copy(alpha = 0.12f) else colors.card,
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) accent.primary.copy(alpha = 0.45f)
                                            else colors.line.copy(alpha = 0.10f),
                                            RoundedCornerShape(12.dp),
                                        )
                                        .clickable { onSelect(site.key) }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = site.name,
                                        color = if (selected) accent.primary else colors.text,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = colors.line.copy(alpha = 0.08f))
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BlinkButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(48.dp),
                        style = BlinkButtonStyle.Ghost,
                    )
                    BlinkButton(
                        text = "刷新首页",
                        onClick = onRefresh,
                        modifier = Modifier.weight(1f).height(48.dp),
                        style = BlinkButtonStyle.Primary,
                    )
                }
            }
        }
    }
}

/** 悬浮式底部 NavigationBar — 加大加长、圆角拉满、悬空。 */
@Composable
fun BottomBar(
    current: NavTab?,
    hazeState: HazeState,
    strength: Float,
    modifier: Modifier = Modifier,
    onSelect: (NavTab) -> Unit,
) {
    val items = listOf(
        NavTab.Home to Icons.Rounded.Home,
        NavTab.Live to Icons.Rounded.LiveTv,
        NavTab.Library to Icons.Rounded.History,
        NavTab.Settings to Icons.Rounded.Person,
    )
    val accent = LocalAccent.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(32.dp))
            .glass(
                hazeState = hazeState,
                strength = (strength + 0.15f).coerceAtMost(1f),
                shape = RoundedCornerShape(32.dp),
                borderAlpha = 0.16f,
                accent = accent.primary,
                dark = BlinkTheme.colors.isDark,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (tab, icon) ->
            BottomNavItem(
                icon = icon,
                label = tab.label,
                selected = tab == current,
                onClick = { onSelect(tab) },
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val tint = if (selected) accent.primary else BlinkTheme.colors.muted
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "navScale",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.scale(scale),
        ) {
            // 选中项带发光光晕底
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (selected) Brush.radialGradient(
                            colors = listOf(
                                accent.primary.copy(alpha = 0.30f),
                                accent.primary.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                        ) else Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Transparent),
                        ),
                    )
                    .padding(7.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (selected) {
                Text(
                    text = label,
                    color = tint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
