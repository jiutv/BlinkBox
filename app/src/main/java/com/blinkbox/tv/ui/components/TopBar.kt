package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.R
import com.blinkbox.tv.ui.AppScreen

@Composable
fun AppTopBar(
    current: AppScreen,
    siteName: String?,
    accent: Color,
    showBack: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onLive: () -> Unit,
    onLibrary: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            BackChip(accent = accent, onClick = onBack)
            Spacer(Modifier.width(16.dp))
        }
        Image(
            painter = painterResource(R.drawable.ic_launcher_art),
            contentDescription = "BlinkBox",
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text("BlinkBox", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "毛玻璃影视聚合",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.width(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavItem("首页", Icons.Rounded.Home, current is AppScreen.Home, accent, onHome)
            NavItem("搜索", Icons.Rounded.Search, current is AppScreen.Search, accent, onSearch)
            NavItem("直播", Icons.Rounded.LiveTv, current is AppScreen.Live, accent, onLive)
            NavItem("收藏", Icons.Rounded.Favorite, current is AppScreen.Library, accent, onLibrary)
            NavItem("设置", Icons.Rounded.Settings, current is AppScreen.Settings, accent, onSettings)
        }
        Spacer(Modifier.weight(1f))
        SourceChip(siteName = siteName ?: "演示模式", accent = accent)
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "navScale")
    val background = when {
        selected -> accent.copy(alpha = 0.92f)
        focused -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.04f)
    }
    val tint = if (selected) Color(0xFF06121F) else Color.White.copy(alpha = 0.78f)

    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(background)
            .border(
                1.dp,
                if (focused) Color.White.copy(alpha = 0.6f) else Color.Transparent,
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BackChip(accent: Color, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (focused) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (focused) accent.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f),
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("返回", color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun SourceChip(siteName: String, accent: Color) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = siteName,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
