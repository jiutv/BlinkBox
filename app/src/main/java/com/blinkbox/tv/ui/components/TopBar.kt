package com.blinkbox.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NavTab(val label: String) {
    Home("首页"),
    Search("搜索"),
    Live("直播"),
    Library("收藏"),
    Settings("设置"),
}

@Composable
fun TopBar(
    current: NavTab,
    hazeState: HazeState,
    strength: Float,
    modifier: Modifier = Modifier,
    onSelect: (NavTab) -> Unit,
) {
    val accent = LocalAccent.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 18.dp)
            .height(58.dp)
            .glass(hazeState, strength, RoundedCornerShape(29.dp))
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "BlinkBox",
            color = BlinkText,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .width(10.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(accent.gradient()),
        )
        Spacer(Modifier.width(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NavTab.entries.forEach { tab ->
                NavPill(
                    label = tab.label,
                    selected = tab == current,
                    onClick = { onSelect(tab) },
                )
            }
        }
        Spacer(Modifier.weight(1f))
        val clock by produceState(initialValue = "") {
            val format = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                value = format.format(Date())
                delay(15_000)
            }
        }
        Text(text = clock, color = BlinkMuted, fontSize = 13.sp)
    }
}

@Composable
private fun NavPill(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val background by animateColorAsState(
        targetValue = when {
            focused -> Color.White.copy(alpha = 0.16f)
            selected -> accent.primary.copy(alpha = 0.20f)
            else -> Color.Transparent
        },
        label = "pillBg",
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
    ) {
        Text(
            text = label,
            color = when {
                focused || selected -> accent.primary
                else -> BlinkMuted
            },
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
