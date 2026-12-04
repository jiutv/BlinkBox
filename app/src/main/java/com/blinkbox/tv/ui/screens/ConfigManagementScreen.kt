package com.blinkbox.tv.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.ConfigSource
import com.blinkbox.tv.ui.theme.BlinkTheme

private enum class SourceTab(val label: String, val type: String) {
    API("点播", "api"),
    LIVE("直播", "live"),
}

/**
 * 多源配置管理（AVBox 风格）。
 * - 顶部分段 tab：点播 / 直播
 * - 每行一个源：名称 + URL + 开关 + 编辑 + 删除
 * - 右上角 + 号添加新源
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigManagementScreen(
    sources: List<ConfigSource>,
    onSave: (List<ConfigSource>) -> Unit,
    onLoad: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BlinkTheme.colors
    var activeTab by remember { mutableStateOf(SourceTab.API) }
    var editing by remember { mutableStateOf<ConfigSource?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = sources
        .filter { it.type == activeTab.type }
        .sortedBy { it.order }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("配置管理") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    titleContentColor = colors.text,
                ),
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "添加源", tint = colors.text)
                    }
                },
            )
        },
        containerColor = colors.ink,
        modifier = modifier,
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            // 顶部 Tab
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SourceTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val count = sources.count { it.type == tab.type }
                    FilterChip(
                        selected = selected,
                        onClick = { activeTab = tab },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (tab == SourceTab.API) Icons.Rounded.Movie else Icons.Rounded.LiveTv,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(tab.label + if (count > 0) " · $count" else "")
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.switchOn,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White,
                            containerColor = colors.card,
                            labelColor = colors.text,
                            leadingIconColor = colors.muted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            selected = selected,
                            enabled = true,
                            selectedBorderColor = colors.switchOn,
                            unselectedBorderColor = colors.line.copy(alpha = 0.12f),
                        ),
                    )
                }
            }

            Divider(color = colors.line.copy(alpha = 0.08f))

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (activeTab == SourceTab.API) Icons.Rounded.Movie else Icons.Rounded.LiveTv,
                            contentDescription = null,
                            tint = colors.muted.copy(alpha = 0.5f),
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "还没有${activeTab.label}源",
                            color = colors.muted,
                            fontSize = 15.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点右上角 + 添加",
                            color = colors.muted.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 16.dp,
                        vertical = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { source ->
                        SourceRow(
                            source = source,
                            colors = colors,
                            onToggle = { enabled ->
                                onSave(sources.map { if (it.id == source.id) it.copy(enabled = enabled) else it })
                                onLoad()
                            },
                            onEdit = { editing = source },
                            onDelete = {
                                onSave(sources.filter { it.id != source.id })
                                onLoad()
                            },
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        SourceEditDialog(
            initial = ConfigSource(type = activeTab.type, order = sources.count { it.type == activeTab.type }),
            onDismiss = { showAddDialog = false },
            onConfirm = { newSource ->
                val updated = sources + newSource
                onSave(updated)
                onLoad()
                showAddDialog = false
            },
        )
    }

    editing?.let { src ->
        SourceEditDialog(
            initial = src,
            onDismiss = { editing = null },
            onConfirm = { newSource ->
                val updated = sources.map { if (it.id == src.id) newSource else it }
                onSave(updated)
                onLoad()
                editing = null
            },
            onDelete = {
                onSave(sources.filter { it.id != src.id })
                onLoad()
                editing = null
            },
        )
    }
}

@Composable
private fun SourceRow(
    source: ConfigSource,
    colors: com.blinkbox.tv.ui.theme.BlinkColors,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val trackColor by animateColorAsState(
        targetValue = if (source.enabled) colors.switchOn else colors.switchOff,
        animationSpec = tween(180),
        label = "switch-track",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 开关 + 勾/X 图标 (AVBox 风格：圆形，选中勾/未选 X)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(trackColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (source.enabled) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.name.ifBlank { source.url.substringAfterLast('/').ifBlank { "未命名" } },
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = source.url,
                color = colors.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = "编辑", tint = colors.muted, modifier = Modifier.size(18.dp))
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = colors.muted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SourceEditDialog(
    initial: ConfigSource,
    onDismiss: () -> Unit,
    onConfirm: (ConfigSource) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val colors = BlinkTheme.colors
    var name by remember { mutableStateOf(initial.name) }
    var url by remember { mutableStateOf(initial.url) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var selectedType by remember { mutableStateOf(initial.type) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        textContentColor = colors.text,
        confirmButton = {
            TextButton(onClick = {
                if (url.isBlank()) return@TextButton
                onConfirm(
                    initial.copy(
                        name = name.trim(),
                        url = url.trim(),
                        enabled = enabled,
                        type = selectedType,
                    ),
                )
            }) {
                Text("保存", color = colors.switchOn)
            }
        },
        dismissButton = {
            onDelete?.let {
                TextButton(onClick = it) {
                    Text("删除", color = Color(0xFFC0392B))
                }
            }
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.muted)
            }
        },
        title = { Text(if (onDelete != null) "编辑源" else "添加源", color = colors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 类型
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("api" to "点播", "live" to "直播").forEach { (type, label) ->
                        val selected = selectedType == type
                        FilterChip(
                            selected = selected,
                            onClick = { selectedType = type },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.switchOn,
                                selectedLabelColor = Color.White,
                                containerColor = colors.card,
                                labelColor = colors.text,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                selected = selected,
                                selectedBorderColor = colors.switchOn,
                                unselectedBorderColor = colors.line.copy(alpha = 0.12f),
                            ),
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（可选）") },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedBorderColor = colors.switchOn,
                        unfocusedBorderColor = colors.line.copy(alpha = 0.15f),
                        focusedLabelColor = colors.switchOn,
                        unfocusedLabelColor = colors.muted,
                        cursorColor = colors.switchOn,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("配置地址 URL") },
                    placeholder = { Text("https://...json") },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedBorderColor = colors.switchOn,
                        unfocusedBorderColor = colors.line.copy(alpha = 0.15f),
                        focusedLabelColor = colors.switchOn,
                        unfocusedLabelColor = colors.muted,
                        cursorColor = colors.switchOn,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("启用", color = colors.text, fontSize = 14.sp)
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.switchOn,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = colors.switchOff,
                        ),
                    )
                }
            }
        },
    )
}
