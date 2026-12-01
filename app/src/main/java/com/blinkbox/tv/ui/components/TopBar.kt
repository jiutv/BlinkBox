package com.blinkbox.tv.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.focus.onFocusChanged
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
    Library("我的"),
    Settings("设置"),
}

/** 悬浮在头图之上的片源栏：左侧片源选择，右侧搜索。 */
@Composable
fun HomeTopBar(
    siteName: String,
    sites: List<SiteConfig>,
    currentKey: String,
    onSelectSite: (String) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    overHero: Boolean = false,
) {
    val accent = LocalAccent.current
    val contentColor = if (overHero) Color.White else BlinkText
    val mutedColor = if (overHero) Color.White.copy(alpha = 0.72f) else BlinkMuted
    val searchBg = if (overHero) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.38f)
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { menuOpen = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "BlinkBox",
                    color = contentColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(Color.White.copy(alpha = if (overHero) 0.35f else 0.24f)),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = siteName,
                    color = contentColor.copy(alpha = 0.86f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 110.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "选择片源",
                    tint = mutedColor,
                    modifier = Modifier.size(18.dp),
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
                .size(36.dp)
                .clip(RoundedCornerShape(50))
                .background(searchBg)
                .clickable(onClick = onSearch),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "搜索",
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 底部导航：首页 / 直播 / 我的 / 设置。 */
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
        NavTab.Library to Icons.Rounded.Person,
        NavTab.Settings to Icons.Rounded.Settings,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(64.dp)
            .glass(hazeState, strength, RoundedCornerShape(26.dp))
            .padding(horizontal = 10.dp),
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
    var focused by remember { mutableStateOf(false) }
    val tint = if (selected || focused) accent.primary else BlinkMuted
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accent.primary.copy(alpha = 0.12f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
