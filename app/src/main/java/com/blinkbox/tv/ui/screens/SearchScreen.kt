package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.EmptyHint
import com.blinkbox.tv.ui.components.MediaGrid
import com.blinkbox.tv.ui.theme.LocalAccent

private val hotKeywords = listOf("星海", "剧集", "动漫", "纪录片", "2026", "综艺")

@Composable
fun SearchScreen(
    state: AppUiState,
    onSearch: (String) -> Unit,
    onItemClick: (MediaItem) -> Unit,
) {
    val accent = LocalAccent.current
    var query by remember { mutableStateOf(state.searchQuery) }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(text = "搜索", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(Modifier.width(12.dp))
            Text(
                text = if (state.demoMode) "在演示片库中搜索" else "多站点聚合搜索",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("输入片名 / 演员 / 地区", color = Color.White.copy(alpha = 0.4f)) },
                textStyle = TextStyle(color = Color.White),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent.primary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                    cursorColor = accent.primary,
                    focusedContainerColor = Color.White.copy(alpha = 0.06f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                ),
                trailingIcon = {
                    IconButton(onClick = { onSearch(query) }) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索", tint = accent.primary)
                    }
                },
                modifier = Modifier.fillMaxWidth(0.55f),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "搜索",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFF06070C),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.primary)
                    .clickable { onSearch(query) }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "热门：",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.45f),
            )
            hotKeywords.forEach { keyword ->
                Text(
                    text = keyword,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .clickable {
                            query = keyword
                            onSearch(keyword)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                state.searching -> CircularProgressIndicator(
                    color = accent.primary,
                    modifier = Modifier.align(Alignment.Center),
                )
                state.searchResults.isNotEmpty() -> MediaGrid(
                    items = state.searchResults,
                    onItemClick = onItemClick,
                )
                state.searched -> EmptyHint(
                    text = "没有找到「${state.searchQuery}」相关内容",
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                else -> EmptyHint(
                    text = "输入关键词，跨站点搜索影视内容",
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}
