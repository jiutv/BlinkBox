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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.launch

@Composable
fun CategoryScreen(
    title: String,
    typeId: String,
    onOpenDetail: (MediaItem) -> Unit,
    onBack: () -> Unit = {},
    loadPage: suspend (String, Int) -> Result<List<MediaItem>>,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val items = remember(typeId) { mutableStateListOf<MediaItem>() }
    var page by remember(typeId) { mutableStateOf(0) }
    var loading by remember(typeId) { mutableStateOf(true) }
    var end by remember(typeId) { mutableStateOf(false) }
    var error by remember(typeId) { mutableStateOf<String?>(null) }

    suspend fun load(next: Int) {
        if (loading && next > 1) return
        loading = true
        error = null
        loadPage(typeId, next)
            .onSuccess { result ->
                items.addAll(result.filter { new ->
                    items.none { it.siteKey == new.siteKey && it.id == new.id }
                })
                page = next
                end = result.isEmpty()
            }
            .onFailure { error = it.message ?: "分类加载失败" }
        loading = false
    }

    LaunchedEffect(typeId) {
        items.clear()
        page = 0
        end = false
        error = null
        loading = true
        loadPage(typeId, 1)
            .onSuccess { result ->
                items.addAll(result)
                page = 1
                end = result.isEmpty()
            }
            .onFailure { error = it.message ?: "分类加载失败" }
        loading = false
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 10.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackButton(onBack = onBack)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(text = title, color = accent.primary, fontSize = 28.sp)
                        Text(
                            text = "共 ${items.size} 个节目 · 第 $page 页",
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        items(items, key = { it.siteKey + it.id }) { item ->
            MediaCard(
                item = item,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenDetail(item) },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                when {
                    loading -> CircularProgressIndicator(color = accent.primary, strokeWidth = 3.dp)
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error.orEmpty(), color = BlinkMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        GhostButton(text = "重试") {
                            scope.launch { load(page.coerceAtLeast(1)) }
                        }
                    }
                    !end -> GhostButton(text = "加载更多") {
                        scope.launch { load(page + 1) }
                    }
                    items.isEmpty() -> Text(
                        text = "当前分类暂无内容，试试其他分类或切换片源",
                        color = BlinkMuted,
                        fontSize = 12.sp,
                    )
                    else -> Text("已经到底啦", color = BlinkMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onBack)
            .onFocusChanged { focused = it.isFocused },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowBackIosNew,
            contentDescription = "返回",
            tint = if (focused) accent.primary else Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 22.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (focused) accent.primary else BlinkMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
