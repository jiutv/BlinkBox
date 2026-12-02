package com.blinkbox.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.AggregatedHit
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SourcePhase
import com.blinkbox.tv.model.SourceState
import com.blinkbox.tv.ui.SearchUiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var query by remember { mutableStateOf("") }
    val fieldFocus = remember { FocusRequester() }

    fun runSearch(keyword: String) {
        val target = keyword.trim()
        if (target.isBlank()) return
        query = target
        onSearch(target)
    }

    LaunchedEffect(Unit) {
        runCatching { fieldFocus.requestFocus() }
    }

    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Text("搜索", color = BlinkText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            text = "跨站点聚合搜索，结果按片名归并，可在详情页换源",
            color = BlinkMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(
                        1.dp,
                        if (query.isNotBlank()) accent.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.16f),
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
                        .focusRequester(fieldFocus),
                )
                if (query.isBlank()) {
                    Text("想看点什么？", color = BlinkMuted, fontSize = 16.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            GhostButton(text = "搜索") { runSearch(query) }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("星际", "量子", "动漫", "综艺", "午夜").forEach { word ->
                SuggestionChip(word) { runSearch(word) }
            }
        }

        if (state.sources.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.sources.forEach { source -> SourceChip(source) }
            }
        }

        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                state.running && state.hits.isEmpty() -> {
                    CircularProgressIndicator(
                        color = accent.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                state.error != null && state.hits.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.error.orEmpty(), color = BlinkMuted, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        GhostButton(text = "重试") { runSearch(state.keyword) }
                    }
                }

                state.hits.isEmpty() && !state.finished && state.sources.isEmpty() -> {
                    Text(
                        text = "搜索结果会显示在这里",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                state.hits.isEmpty() && state.finished -> {
                    Text(
                        text = "“${state.keyword}” 没有找到结果",
                        color = BlinkMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 60.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "“${state.keyword}” 聚合 ${state.hits.size} 部",
                                    color = BlinkMuted,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = if (state.running) {
                                        "扫描中 ${state.finishedSites}/${state.totalSites}"
                                    } else {
                                        "已扫描 ${state.totalSites} 个源"
                                    },
                                    color = if (state.running) accent.primary else BlinkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        items(state.hits, key = { it.key }) { hit ->
                            AggregateCard(hit = hit, onClick = { onOpenDetail(hit.best) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AggregateCard(hit: AggregatedHit, onClick: () -> Unit) {
    Column(Modifier.width(140.dp)) {
        MediaCard(item = hit.best, onClick = onClick)
        Text(
            text = "${hit.sourceCount} 个源 · ${hit.siteNames}",
            color = BlinkMuted,
            fontSize = 10.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
    }
}

@Composable
private fun SourceChip(source: SourceState) {
    val accent = LocalAccent.current
    val color = when (source.phase) {
        SourcePhase.Done -> accent.primary
        SourcePhase.Running -> accent.secondary
        SourcePhase.Failed -> Color(0xFFFF7A7A)
        SourcePhase.Pending -> BlinkMuted
    }
    val label = when (source.phase) {
        SourcePhase.Done -> "${source.siteName} ${source.count}"
        SourcePhase.Running -> "${source.siteName} 搜索中"
        SourcePhase.Failed -> "${source.siteName} 失败"
        SourcePhase.Pending -> "${source.siteName} 等待"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (source.phase == SourcePhase.Running) {
            CircularProgressIndicator(
                color = color,
                strokeWidth = 1.5.dp,
                modifier = Modifier.size(10.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(text = label, color = color, fontSize = 11.sp)
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(140), label = "sug",
    )
    Box(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(if (pressed) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(text = text, color = BlinkText.copy(alpha = if (pressed) 1f else 0.72f), fontSize = 12.sp)
    }
}
