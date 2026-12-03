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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun LibraryScreen(
    state: UiState,
    onOpenDetail: (MediaItem) -> Unit,
    onResumeHistory: (HistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onClearFavorites: () -> Unit,
    onRemoveHistoryBatch: (List<HistoryEntry>) -> Unit,
    onRemoveFavoritesBatch: (List<Favorite>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = 历史, 1 = 收藏
    var confirmClear by remember { mutableStateOf(false) }
    // 多选编辑模式（参考 AVBox CollectPage：长按进入、点按切换、批量删除）
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmBatch by remember { mutableStateOf(false) }
    val isHistory = tab == 0
    val history = state.history
    val favorites = state.favorites
    val isEmpty = if (isHistory) history.isEmpty() else favorites.isEmpty()
    val siteKeys = state.sites.map { it.key }.toSet()
    val allKeys = if (isHistory) {
        history.map { "${it.siteKey}:${it.id}" }.toSet()
    } else {
        favorites.map { "${it.siteKey}:${it.id}" }.toSet()
    }

    fun exitEdit() {
        editing = false
        selected = emptySet()
    }

    fun toggle(key: String) {
        selected = if (key in selected) selected - key else selected + key
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 标题 + 右上角操作
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (editing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "已选 ${selected.size} 项",
                        color = BlinkTheme.colors.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        selected = if (selected.size == allKeys.size) emptySet() else allKeys
                    }) {
                        Text(
                            text = if (selected.size == allKeys.size) "取消全选" else "全选",
                            color = accent.primary,
                            fontSize = 13.sp,
                        )
                    }
                    TextButton(
                        enabled = selected.isNotEmpty(),
                        onClick = { confirmBatch = true },
                    ) {
                        Text(
                            text = "删除",
                            color = if (selected.isEmpty()) BlinkTheme.colors.muted.copy(alpha = 0.4f) else Color(0xFFFF8A8A),
                            fontSize = 13.sp,
                        )
                    }
                    TextButton(onClick = { exitEdit() }) {
                        Text("完成", color = BlinkTheme.colors.muted, fontSize = 13.sp)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "记录",
                        color = BlinkTheme.colors.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BlinkTheme.colors.overlay.copy(alpha = if (isEmpty) 0.03f else 0.07f))
                            .clickable(enabled = !isEmpty) { confirmClear = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "清空",
                            tint = if (isEmpty) BlinkTheme.colors.muted.copy(alpha = 0.35f) else BlinkTheme.colors.text.copy(alpha = 0.9f),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        // 左右两个胶囊：历史 / 收藏
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SegmentPill(
                    text = "历史",
                    count = history.size,
                    selected = isHistory,
                    accent = accent.primary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (!isHistory) exitEdit()
                        tab = 0
                    },
                )
                SegmentPill(
                    text = "收藏",
                    count = favorites.size,
                    selected = !isHistory,
                    accent = accent.primary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (isHistory) exitEdit()
                        tab = 1
                    },
                )
            }
        }

        if (isEmpty) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    text = if (isHistory) "还没有观看记录" else "还没有收藏",
                    hint = if (isHistory) "播放过的内容会自动出现在这里" else "在播放页点「收藏」即可加入",
                )
            }
        } else if (isHistory) {
            items(history, key = { it.siteKey + ":" + it.id }) { entry ->
                val key = "${entry.siteKey}:${entry.id}"
                val isSelected = key in selected
                // 配置里找不到对应站点时提示源失效（配置尚未加载时不误判）
                val sourceMissing = siteKeys.isNotEmpty() && entry.siteKey !in siteKeys
                val typeLabel = buildString {
                    if (entry.episodeName.isNotBlank()) append(entry.episodeName)
                    if (entry.finished) {
                        if (isNotEmpty()) append(" · ")
                        append("已看完")
                    } else if (entry.progress > 0f) {
                        if (isNotEmpty()) append(" · ")
                        append("${(entry.progress * 100).toInt()}%")
                    }
                }
                val item = entry.toMediaItem().copy(
                    remarks = entry.episodeName.ifBlank { null },
                    typeName = typeLabel.ifBlank { null },
                )
                SelectableCard(
                    selected = isSelected,
                    editing = editing,
                    accent = accent.primary,
                ) {
                    MediaCard(
                        item = item,
                        progress = entry.progress,
                        badge = if (sourceMissing) "源失效" else null,
                        onClick = {
                            if (editing) toggle(key) else onResumeHistory(entry)
                        },
                        onLongClick = {
                            if (!editing) {
                                editing = true
                                selected = setOf(key)
                            }
                        },
                    )
                }
            }
        } else {
            items(favorites, key = { it.siteKey + ":" + it.id }) { favorite ->
                val key = "${favorite.siteKey}:${favorite.id}"
                val isSelected = key in selected
                // 配置里找不到对应站点时提示源失效（配置尚未加载时不误判）
                val sourceMissing = siteKeys.isNotEmpty() && favorite.siteKey !in siteKeys
                val item = favorite.toMediaItem().copy(
                    typeName = favorite.siteName.ifBlank { null },
                )
                SelectableCard(
                    selected = isSelected,
                    editing = editing,
                    accent = accent.primary,
                ) {
                    MediaCard(
                        item = item,
                        badge = if (sourceMissing) "源失效" else null,
                        onClick = {
                            if (editing) toggle(key) else onOpenDetail(item)
                        },
                        onLongClick = {
                            if (!editing) {
                                editing = true
                                selected = setOf(key)
                            }
                        },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = BlinkTheme.colors.surface,
            title = { Text(if (isHistory) "清空全部观看记录？" else "清空全部收藏？", color = BlinkTheme.colors.text, fontSize = 16.sp) },
            text = {
                Text(
                    text = "此操作不可恢复",
                    color = BlinkTheme.colors.muted,
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (isHistory) onClearHistory() else onClearFavorites()
                }) {
                    Text("清空", color = Color(0xFFFF8A8A), fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("取消", color = BlinkTheme.colors.muted, fontSize = 13.sp)
                }
            },
        )
    }

    if (confirmBatch) {
        AlertDialog(
            onDismissRequest = { confirmBatch = false },
            containerColor = BlinkTheme.colors.surface,
            title = {
                Text(
                    text = if (isHistory) "删除选中的 ${selected.size} 条记录？" else "取消选中的 ${selected.size} 个收藏？",
                    color = BlinkTheme.colors.text,
                    fontSize = 16.sp,
                )
            },
            text = { Text("此操作不可恢复", color = BlinkTheme.colors.muted, fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmBatch = false
                    if (isHistory) {
                        onRemoveHistoryBatch(history.filter { "${it.siteKey}:${it.id}" in selected })
                    } else {
                        onRemoveFavoritesBatch(favorites.filter { "${it.siteKey}:${it.id}" in selected })
                    }
                    exitEdit()
                }) {
                    Text("删除", color = Color(0xFFFF8A8A), fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatch = false }) {
                    Text("取消", color = BlinkTheme.colors.muted, fontSize = 13.sp)
                }
            },
        )
    }
}

/** 编辑模式下给卡片叠加选中遮罩与勾选角标。 */
@Composable
private fun SelectableCard(
    selected: Boolean,
    editing: Boolean,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Box {
        content()
        if (editing) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = if (selected) 0.38f else 0.18f))
                    .then(
                        if (selected) Modifier.border(2.dp, accent, RoundedCornerShape(16.dp)) else Modifier,
                    ),
            )
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentPill(
    text: String,
    count: Int,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f))
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.65f) else BlinkTheme.colors.overlay.copy(alpha = 0.08f),
                RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                color = if (selected) accent else BlinkTheme.colors.muted,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Spacer(Modifier.size(5.dp))
            Text(
                text = "$count",
                color = if (selected) accent.copy(alpha = 0.8f) else BlinkTheme.colors.muted.copy(alpha = 0.6f),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun EmptyState(text: String, hint: String) {
    val accent = LocalAccent.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 90.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 氛围 radial 光晕底
        Box(
            Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(60.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.primary.copy(alpha = 0.18f),
                            accent.primary.copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = accent.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(52.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(text = text, color = BlinkTheme.colors.text.copy(alpha = 0.85f), fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            Text(text = hint, color = BlinkTheme.colors.muted.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}
