package com.blinkbox.tv.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.blinkbox.tv.model.ConfigLine
import com.blinkbox.tv.model.ConfigSource
import com.blinkbox.tv.ui.theme.BlinkTheme

private enum class SourceTab(val label: String, val type: String) {
    API("点播", "api"),
    LIVE("直播", "live"),
}

/**
 * 多源配置管理（AVBox 风格）。
 * - 顶部：返回、标题、+ 号（添加当前分类的源）
 * - 分段 tab：点播 / 直播，居中显示
 * - 每行一个源：名称 + URL + 开关 + 编辑 + 删除
 */
@Composable
fun ConfigManagementScreen(
    sources: List<ConfigSource>,
    onSave: (List<ConfigSource>) -> Unit,
    onBack: () -> Unit,
    loading: Boolean = false,
    message: String? = null,
    depotLines: List<ConfigLine> = emptyList(),
    activeLineUrl: String? = null,
    hasRollback: Boolean = false,
    spiderAvailable: Boolean = false,
    onSelectLine: (String) -> Unit = {},
    onRollback: () -> Unit = {},
    onTestSpider: () -> Unit = {},
    onExportSources: (Uri) -> Unit = {},
    onImportSources: (Uri) -> Unit = {},
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = BlinkTheme.colors
    var activeTab by remember { mutableStateOf(SourceTab.API) }
    var editing by remember { mutableStateOf<ConfigSource?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = sources
        .filter { it.type == activeTab.type }
        .sortedBy { it.order }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExportSources) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportSources) }

    // 仅在同类源之间交换位置，并重排全部 order，避免重复 order 导致顺序不变
    fun move(source: ConfigSource, delta: Int) {
        val all = sources.sortedBy { it.order }.toMutableList()
        val index = all.indexOfFirst { it.id == source.id }
        if (index < 0) return
        var target = index + delta
        while (target in all.indices && all[target].type != source.type) target += delta
        if (target !in all.indices) return
        val tmp = all[index]
        all[index] = all[target]
        all[target] = tmp
        onSave(all.mapIndexed { position, item -> item.copy(order = position) })
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.ink),
    ) {
        // 顶栏：返回 + 标题 + 添加（透明底，不用白条）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.text,
                )
            }
            Text(
                text = "配置管理",
                color = colors.text,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showAddDialog = true }) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "添加${activeTab.label}源",
                    tint = colors.text,
                )
            }
        }

        // 点播 / 直播：居中一左一右
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val count = sources.count { it.type == tab.type }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) colors.switchOn else Color.Transparent)
                        .border(
                            1.dp,
                            if (selected) colors.switchOn else colors.line.copy(alpha = 0.18f),
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { activeTab = tab }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (tab == SourceTab.API) Icons.Rounded.Movie else Icons.Rounded.LiveTv,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (selected) Color.White else colors.muted,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tab.label + if (count > 0) " · $count" else "",
                            color = if (selected) Color.White else colors.text,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        )
                    }
                }
                if (tab != SourceTab.entries.last()) Spacer(Modifier.width(10.dp))
            }
        }

        Divider(color = colors.line.copy(alpha = 0.08f))

        // 加载状态 / 失败提示：之前只存在 UiState 里，页面完全看不到
        if (loading || !message.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = colors.switchOn,
                    )
                }
                Text(
                    text = message ?: "正在加载…",
                    color = if (!loading && message?.contains("失败") == true) {
                        Color(0xFFC0392B)
                    } else {
                        colors.muted
                    },
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                if (!loading) {
                    TextButton(onClick = onRetry) {
                        Text("重新加载", color = colors.switchOn, fontSize = 12.sp)
                    }
                }
            }
        }

        // 配置仓库线路：一个地址内部有多条线路时，允许手动切换
        if (depotLines.size > 1) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("配置线路", color = colors.muted, fontSize = 11.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    depotLines.forEach { line ->
                        val selected = line.url == activeLineUrl
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (selected) colors.switchOn else colors.card)
                                .border(
                                    1.dp,
                                    if (selected) colors.switchOn else colors.line.copy(alpha = 0.12f),
                                    RoundedCornerShape(18.dp),
                                )
                                .clickable { onSelectLine(line.url) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = line.name.take(18),
                                fontSize = 12.sp,
                                color = if (selected) Color.White else colors.text,
                            )
                        }
                    }
                }
            }
        }

        // 工具：Spider 自检 / 导入导出 / 回滚
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spiderAvailable) {
                TextButton(onClick = onTestSpider) {
                    Text("Spider 自检", color = colors.switchOn, fontSize = 12.sp)
                }
            }
            TextButton(onClick = { exportLauncher.launch("blinkbox-sources.json") }) {
                Text("导出源", color = colors.switchOn, fontSize = 12.sp)
            }
            TextButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            ) {
                Text("导入源", color = colors.switchOn, fontSize = 12.sp)
            }
            if (hasRollback) {
                TextButton(onClick = onRollback) {
                    Text("回滚配置", color = colors.switchOn, fontSize = 12.sp)
                }
            }
        }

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
                            text = if (activeTab == SourceTab.LIVE) {
                                "点播源配置里自带的直播会自动加载"
                            } else {
                                "点右上角 + 添加点播源"
                            },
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
                    itemsIndexed(filtered, key = { _, it -> it.id }) { index, source ->
                        SourceRow(
                            source = source,
                            colors = colors,
                            onToggle = { enabled ->
                                onSave(sources.map { if (it.id == source.id) it.copy(enabled = enabled) else it })
                            },
                            onEdit = { editing = source },
                            canMoveUp = index > 0,
                            canMoveDown = index < filtered.lastIndex,
                            onMoveUp = { move(source, -1) },
                            onMoveDown = { move(source, 1) },
                        )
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
                editing = null
            },
            onDelete = {
                onSave(sources.filter { it.id != src.id })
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
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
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

        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(30.dp)) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = "上移",
                tint = colors.muted.copy(alpha = if (canMoveUp) 0.9f else 0.25f),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(30.dp)) {
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = "下移",
                tint = colors.muted.copy(alpha = if (canMoveDown) 0.9f else 0.25f),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = "编辑", tint = colors.muted, modifier = Modifier.size(18.dp))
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

    val typeLabel = if (initial.type == "live") "直播" else "点播"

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
        title = { Text(if (onDelete != null) "编辑${typeLabel}源" else "添加${typeLabel}源", color = colors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
