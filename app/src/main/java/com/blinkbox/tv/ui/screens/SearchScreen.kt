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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    onOpenDetail: (MediaItem) -> Unit,
    onSearch: suspend (String) -> List<MediaItem>,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }

    fun runSearch(keyword: String) {
        val target = keyword.trim()
        if (target.isBlank()) return
        query = target
        loading = true
        scope.launch {
            results = onSearch(target)
            loading = false
            searched = true
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { fieldFocus.requestFocus() }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 44.dp)) {
        Text("搜索", color = BlinkText, fontSize = 28.sp)
        Text(
            text = "输入片名或关键词，支持遥控器方向键与软键盘",
            color = BlinkMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(520.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(
                        1.dp,
                        if (fieldFocused) accent.primary else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(26.dp),
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = BlinkText, fontSize = 16.sp),
                    cursorBrush = SolidColor(accent.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldFocus)
                        .onFocusChanged { fieldFocused = it.isFocused },
                )
                if (query.isBlank()) {
                    Text("想看点什么？", color = BlinkMuted, fontSize = 16.sp)
                }
            }
            Spacer(Modifier.width(14.dp))
            GhostButton(text = "搜索") { runSearch(query) }
            Spacer(Modifier.width(10.dp))
            GhostButton(text = "清空") {
                query = ""
                results = emptyList()
                searched = false
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("星际", "量子", "动漫", "综艺", "午夜").forEach { word ->
                SuggestionChip(word) { runSearch(word) }
            }
        }

        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxSize()) {
            if (loading) {
                CircularProgressIndicator(
                    color = accent.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else if (!searched) {
                Text(
                    text = "搜索结果会显示在这里",
                    color = BlinkMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 60.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "“$query” 找到 ${results.size} 个结果",
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    items(results, key = { it.siteKey + it.id }) { item ->
                        MediaCard(item = item, onClick = { onOpenDetail(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (focused) accent.primary else Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(text = text, color = if (focused) accent.primary else BlinkMuted, fontSize = 12.sp)
    }
}
