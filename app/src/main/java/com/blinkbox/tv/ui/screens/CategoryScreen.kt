package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.EmptyHint
import com.blinkbox.tv.ui.components.MediaGrid
import com.blinkbox.tv.ui.components.focusGlow
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun CategoryScreen(
    state: AppUiState,
    onSelectCategory: (Category) -> Unit,
    onItemClick: (MediaItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(text = "分类", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(Modifier.width(12.dp))
            Text(
                text = if (state.demoMode) "演示数据 · 可在设置中接入配置源" else "站点：${state.site?.name ?: "-"}",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.categories, key = { it.id }) { category ->
                CategoryChip(
                    name = category.name,
                    selected = category.name == state.categoryTitle,
                    onClick = { onSelectCategory(category) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                state.loadingCategory && state.categoryItems.isEmpty() -> {
                    CircularProgressIndicator(
                        color = LocalAccent.current.primary,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                state.categoryItems.isEmpty() -> {
                    EmptyHint(
                        text = "暂无内容",
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                else -> {
                    MediaGrid(items = state.categoryItems, onItemClick = onItemClick)
                }
            }
            if (state.categoryHasMore) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onLoadMore)
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = if (state.loadingCategory) "正在加载…" else "加载更多",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    Text(
        text = name,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
        modifier = Modifier
            .clip(shape)
            .background(if (selected) accent.primary.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .focusGlow(focused || selected, accent.primary, shape)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}
