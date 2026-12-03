package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = BlinkTheme.colors.surface.copy(alpha = 0.95f),
            ) {
                sites.forEach { site ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = site.name,
                                color = if (site.key == currentKey) accent.primary else BlinkTheme.colors.text,
                                fontSize = 13.sp,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSelectSite(site.key)
                        },
                    )
                }
                HorizontalDivider(color = BlinkTheme.colors.overlay.copy(alpha = 0.08f))
                DropdownMenuItem(
                    text = { Text("刷新首页", color = BlinkTheme.colors.text, fontSize = 13.sp) },
                    onClick = {
                        menuOpen = false
                        onRefresh()
                    },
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
