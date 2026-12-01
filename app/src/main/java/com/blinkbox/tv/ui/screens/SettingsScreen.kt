package com.blinkbox.tv.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.theme.AccentPalettes
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun SettingsScreen(
    state: UiState,
    onSaveConfig: (String) -> Unit,
    onReloadConfig: () -> Unit,
    onRollbackConfig: () -> Unit,
    onSaveWallpaper: (String) -> Unit,
    onAccent: (Int) -> Unit,
    onGlass: (Float) -> Unit,
    onMotion: (Boolean) -> Unit,
    diagnostics: List<String>,
    onClearDiagnostics: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val clipboard = LocalClipboardManager.current
    var configUrl by remember(state.settings.configUrl) { mutableStateOf(state.settings.configUrl) }
    var wallpaper by remember(state.settings.wallpaper) { mutableStateOf(state.settings.wallpaper) }
    var sandboxUrl by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExportBackup) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportBackup) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 44.dp, end = 44.dp, bottom = 60.dp),
    ) {
        // ── 顶部用户 Banner ──────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.045f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(accent.primary.copy(alpha = 0.22f))
                    .border(2.dp, accent.primary.copy(alpha = 0.5f), RoundedCornerShape(36.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(40.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("我的", color = BlinkText, fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(
                    text = "BlinkBox · 毛玻璃影视聚合客户端",
                    color = BlinkMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 10.dp)) {
                    MiniStat("收藏", "${state.favorites.size}")
                    MiniStat("历史", "${state.history.size}")
                    MiniStat("站点", "${state.sites.size}")
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ── 接口配置 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Cloud,
            iconTint = Color(0xFF60A5FA),
            title = "接口配置",
            subtitle = buildString {
                append(if (configUrl.isBlank()) "尚未配置" else configUrl.substringAfterLast('/').ifBlank { configUrl })
                if (state.hasRollback) append("  ·  可回滚")
            },
        ) {
            InputRow(
                value = configUrl,
                placeholder = "https://example.com/tvbox.json",
                onChange = { configUrl = it },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(text = "保存并加载") { onSaveConfig(configUrl) }
                GhostButton(text = "重新加载") { onReloadConfig() }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(text = "清空配置") {
                    configUrl = ""
                    onSaveConfig("")
                }
                if (state.hasRollback) {
                    GhostButton(text = "回滚上一份") { onRollbackConfig() }
                }
            }
            if (state.configLoading) {
                Text("正在加载配置…", color = BlinkMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
            }
            if (!state.configMessage.isNullOrBlank()) {
                Text(
                    text = state.configMessage.orEmpty(),
                    color = BlinkMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            if (state.lastGoodAt > 0L) {
                Text(
                    text = "上次成功：${formatTime(state.lastGoodAt)}",
                    color = BlinkMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 网页沙箱 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Language,
            iconTint = Color(0xFF34D399),
            title = "网页沙箱",
            subtitle = "打开任意网页，自动嗅探 m3u8 / mp4",
        ) {
            InputRow(
                value = sandboxUrl,
                placeholder = "https://example.com",
                onChange = { sandboxUrl = it },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(text = "打开网页") {
                    val target = sandboxUrl.trim()
                    if (target.isNotBlank()) onOpenWeb(target)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 壁纸 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Image,
            iconTint = Color(0xFFF472B6),
            title = "壁纸",
            subtitle = if (wallpaper.isBlank()) "未设置" else "已设置背景",
        ) {
            InputRow(
                value = wallpaper,
                placeholder = "https://example.com/wallpaper.jpg",
                onChange = { wallpaper = it },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(text = "应用壁纸") { onSaveWallpaper(wallpaper) }
                GhostButton(text = "清除壁纸") {
                    wallpaper = ""
                    onSaveWallpaper("")
                }
            }
        }

        Spacer(Modifier.height(26.dp))

        // 视觉设置分组标题
        SectionTitle("外观")
        Spacer(Modifier.height(12.dp))

        // ── 主题色 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Palette,
            iconTint = Color(0xFFA78BFA),
            title = "主题色",
            subtitle = "影响高亮、按钮与氛围光斑",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentPalettes.forEachIndexed { index, palette ->
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.gradient())
                            .border(
                                width = if (index == state.settings.accentIndex) 3.dp else 1.dp,
                                color = if (index == state.settings.accentIndex) Color.White else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { onAccent(index) },
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 毛玻璃 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.BlurOn,
            iconTint = Color(0xFF38BDF8),
            title = "毛玻璃强度",
            subtitle = when {
                state.settings.glassStrength < 0.5f -> "轻盈"
                state.settings.glassStrength < 0.8f -> "标准"
                else -> "厚重"
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0.35f to "轻盈", 0.65f to "标准", 0.9f to "厚重").forEach { (value, label) ->
                    ChoiceChip(
                        text = label,
                        selected = kotlin.math.abs(state.settings.glassStrength - value) < 0.05f,
                    ) { onGlass(value) }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 动态氛围 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.AutoAwesome,
            iconTint = Color(0xFFFB923C),
            title = "动态氛围",
            subtitle = if (state.settings.ambientMotion) "已开启" else "已关闭",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip("开启", state.settings.ambientMotion) { onMotion(true) }
                ChoiceChip("关闭", !state.settings.ambientMotion) { onMotion(false) }
            }
        }

        Spacer(Modifier.height(26.dp))

        // 数据分组标题
        SectionTitle("数据")
        Spacer(Modifier.height(12.dp))

        // ── 备份 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Backup,
            iconTint = Color(0xFF4ADE80),
            title = "备份与恢复",
            subtitle = "导出收藏、历史与设置",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(text = "导出备份") {
                    exportLauncher.launch("blinkbox-backup.json")
                }
                GhostButton(text = "导入备份") {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 诊断 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.BugReport,
            iconTint = Color(0xFFF87171),
            title = "诊断日志",
            subtitle = "最近 8 条网络与加载记录",
        ) {
            if (diagnostics.isEmpty()) {
                Text("暂无日志", color = BlinkMuted, fontSize = 11.sp)
            } else {
                diagnostics.takeLast(8).forEach { line ->
                    Text(
                        text = line,
                        color = BlinkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(text = "复制日志") {
                    clipboard.setText(AnnotatedString(diagnostics.joinToString("\n")))
                }
                GhostButton(text = "清空日志") { onClearDiagnostics() }
            }
        }

        Spacer(Modifier.height(26.dp))
        Text(
            text = "BlinkBox v1.1.7  ·  收藏 ${state.favorites.size} 部  ·  历史 ${state.history.size} 条  ·  可用站点 ${state.sites.size}",
            color = BlinkMuted,
            fontSize = 11.sp,
        )
    }
}

// ── 顶部 banner 里的小数字统计 ──────────────────────────────────────
@Composable
private fun MiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, color = BlinkText, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(label, color = BlinkMuted, fontSize = 10.sp)
    }
}

// ── 分组标题 ──────────────────────────────────────
@Composable
private fun SectionTitle(text: String) {
    Text(text, color = BlinkMuted, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
}

// ── 带图标的可展开卡片（聚焦高亮 + 右箭头） ──────────────────────────────────────
@Composable
private fun SettingCardExpandable(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (focused) accent.primary.copy(alpha = 0.08f)
                else Color.White.copy(alpha = 0.04f),
            )
            .border(
                1.dp,
                if (focused) accent.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(20.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { expanded = !expanded }
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 彩色图标块
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconTint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }

            // 标题 + 副标题
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = BlinkText, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Text(subtitle, color = BlinkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            // 右箭头（展开时旋转）
            Icon(
                imageVector = Icons.Rounded.ArrowForwardIos,
                contentDescription = if (expanded) "收起" else "展开",
                tint = if (focused) accent.primary.copy(alpha = 0.8f) else BlinkMuted,
                modifier = Modifier
                    .size(14.dp)
                    .let { if (expanded) it.clip(RoundedCornerShape(0)) else it },
            )
        }

        // 展开内容
        if (expanded) {
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

// ── 输入框 ──────────────────────────────────────
@Composable
private fun InputRow(value: String, placeholder: String, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(
                1.dp,
                if (focused) accent.primary else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(23.dp),
            )
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = BlinkText, fontSize = 13.sp),
            cursorBrush = SolidColor(accent.primary),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
        if (value.isBlank()) {
            Text(placeholder, color = BlinkMuted.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
}

// ── 选择 chip ──────────────────────────────────────
@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> Color.White.copy(alpha = 0.18f)
                    selected -> accent.primary.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.05f)
                },
            )
            .border(
                1.dp,
                if (selected || focused) accent.primary else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(18.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(text, color = if (selected || focused) accent.primary else BlinkMuted, fontSize = 12.sp)
    }
}

private fun formatTime(timestamp: Long): String {
    if (timestamp <= 0L) return "—"
    return runCatching {
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(timestamp))
    }.getOrDefault("—")
}
