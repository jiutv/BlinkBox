package com.blinkbox.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.CategoryPage
import com.blinkbox.tv.model.FilterGroup
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.launch

@Composable
fun CategoryScreen(
    title: String,
    typeId: String,
    onOpenDetail: (MediaItem) -> Unit,
    onBack: () -> Unit = {},
    loadPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val items = remember(typeId) { mutableStateListOf<MediaItem>() }
    val selected = remember(typeId) { mutableStateMapOf<String, String>() }
    var filters by remember(typeId) { mutableStateOf<List<FilterGroup>>(emptyList()) }
    var page by remember(typeId) { mutableStateOf(0) }
    var loading by remember(typeId) { mutableStateOf(false) }
    var end by remember(typeId) { mutableStateOf(false) }
    var error by remember(typeId) { mutableStateOf<String?>(null) }

    suspend fun reload() {
        items.clear()
        page = 0
        end = false
        error = null
        loading = true
        loadPage(typeId, 1, selected.toMap())
            .onSuccess { result ->
                filters = result.filters
                items.addAll(result.items)
                page = 1
                end = result.items.isEmpty()
            }
            .onFailure { error = it.message ?: "分类加载失败" }
        loading = false
    }

    suspend fun load(next: Int) {
        if (loading) return
        loading = true
        error = null
        loadPage(typeId, next, selected.toMap())
            .onSuccess { result ->
                if (result.filters.isNotEmpty()) filters = result.filters
                items.addAll(result.items.filter { new ->
                    items.none { it.siteKey == new.siteKey && it.id == new.id }
                })
                page = next
                end = result.items.isEmpty()
            }
            .onFailure { error = it.message ?: "分类加载失败" }
        loading = false
    }

    LaunchedEffect(typeId) {
        reload()
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 60.dp),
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
                if (filters.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filters.forEach { group ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = group.name,
                                    color = BlinkMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.width(64.dp),
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    items(group.values) { value ->
                                        FilterChip(
                                            text = value.name,
                                            active = selected[group.key].orEmpty() == value.value,
                                        ) {
                                            selected[group.key] = value.value
                                            scope.launch { reload() }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        gridItems(items, key = { it.siteKey + it.id }) { item ->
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
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) accent.primary else Color.White.copy(alpha = 0.75f),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowBackIosNew,
            contentDescription = "返回",
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(140), label = "catG",
    )
    Box(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(24.dp))
            .background(if (pressed) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = BlinkText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
