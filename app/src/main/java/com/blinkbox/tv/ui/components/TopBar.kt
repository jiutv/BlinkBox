package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState

enum class NavTab(val label: String) {
    Home("首页"),
    Search("搜索"),
    Live("直播"),
    Library("记录"),
    Settings("我的"),
}

/** 首页顶部栏：左侧片源选择（毛玻璃），右侧搜索（毛玻璃）。 */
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
    val contentColor = if (overHero) Color.White else BlinkText
    val mutedColor = if (overHero) Color.White.copy(alpha = 0.72f) else BlinkMuted
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .glass(
                        hazeState = hazeState,
                        strength = glassStrength,
                        shape = RoundedCornerShape(20.dp),
                        borderAlpha = 0.12f,
                    )
                    .clickable { menuOpen = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = siteName,
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "选择片源",
                    tint = mutedColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = Color(0xF21E1712),
            ) {
                sites.forEach { site ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = site.name,
                                color = if (site.key == currentKey) accent.primary else BlinkText,
                                fontSize = 13.sp,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSelectSite(site.key)
                        },
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                DropdownMenuItem(
                    text = { Text("刷新首页", color = BlinkText, fontSize = 13.sp) },
                    onClick = {
                        menuOpen = false
                        onRefresh()
                    },
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(50))
                .glass(
                    hazeState = hazeState,
                    strength = glassStrength,
                    shape = RoundedCornerShape(50),
                    borderAlpha = 0.12f,
                )
                .clickable(onClick = onSearch),
            contentAlignment = Alignment.Center,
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

/** 手机底部 NavigationBar — Liquid Glass + 选中项发光 + 动效。 */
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
        NavTab.Settings to Icons.Rounded.Bolt,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .glass(
                hazeState = hazeState,
                strength = strength,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                borderAlpha = 0.14f,
            )
            .navigationBarsPadding()
            .height(60.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (tab, icon) ->
            BottomNavItem(
                icon = icon,
                label = tab.label,
                selected = tab == current,
                onClick = { onSelect(tab) },
                modifier = Modifier.weight(1f),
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
    val tint = if (selected) accent.primary else BlinkMuted
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "navScale",
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // 选中项加发光光晕底
        if (selected) {
            Box(
                Modifier
                    .scale(scale)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accent.primary.copy(alpha = 0.28f),
                                accent.primary.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(22.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
