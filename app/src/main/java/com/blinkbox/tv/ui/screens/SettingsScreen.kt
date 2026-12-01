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
    onSpider: (Boolean) -> Unit,
    onTestSpider: () -> Unit,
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
        Text("设置", color = BlinkText, fontSize = 28.sp)
        Text(
            text = "BlinkBox · 毛玻璃影视聚合客户端",
            color = BlinkMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(26.dp))

        SettingCard(title = "接口配置", subtitle = "加载失败会保留上一份可用配置，可随时回滚") {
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

        Spacer(Modifier.height(18.dp))
        SettingCard(
            title = "网页沙箱（实验）",
            subtitle = "打开任意网页，自动嗅探 m3u8 / mp4 地址并交给播放器",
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

        Spacer(Modifier.height(18.dp))
        SettingCard(title = "壁纸", subtitle = "填写图片直链，作为全局背景") {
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

        Spacer(Modifier.height(18.dp))
        SettingCard(title = "主题色", subtitle = "影响高亮、按钮与氛围光斑") {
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

        Spacer(Modifier.height(18.dp))
        SettingCard(title = "毛玻璃强度", subtitle = "数值越高，模糊与折射越明显") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0.35f to "轻盈", 0.65f to "标准", 0.9f to "厚重").forEach { (value, label) ->
                    ChoiceChip(
                        text = label,
                        selected = kotlin.math.abs(state.settings.glassStrength - value) < 0.05f,
                    ) { onGlass(value) }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SettingCard(title = "动态氛围", subtitle = "背景光斑缓慢漂移，关闭可省电") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip("开启", state.settings.ambientMotion) { onMotion(true) }
                ChoiceChip("关闭", !state.settings.ambientMotion) { onMotion(false) }
            }
        }

        Spacer(Modifier.height(18.dp))
        SettingCard(
            title = "Spider 运行时（实验）",
            subtitle = "type 3 站点在 :spider 独立进程加载 JAR，默认关闭",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip("开启", state.settings.spiderEnabled) { onSpider(true) }
                ChoiceChip("关闭", !state.settings.spiderEnabled) { onSpider(false) }
            }
            Text(
                text = "开启后会显示配置里的 type 3 站点。JAR 只在独立进程运行，崩溃不会影响主界面。",
                color = BlinkMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
            Spacer(Modifier.height(10.dp))
            GhostButton(text = "测试当前站点") { onTestSpider() }
        }

        Spacer(Modifier.height(18.dp))
        SettingCard(
            title = "备份与恢复",
            subtitle = "导出收藏、历史、直播收藏与设置；不包含配置正文和日志",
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

        Spacer(Modifier.height(18.dp))
        SettingCard(title = "诊断日志", subtitle = "最近 8 条网络与加载记录，仅保存在内存") {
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
            text = "当前站点：${state.currentSite?.name ?: "未选择"}   ·   可用站点：${state.sites.size}   ·   收藏 ${state.favorites.size} 部",
            color = BlinkMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun SettingCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(22.dp),
    ) {
        Text(title, color = BlinkText, fontSize = 16.sp)
        Text(subtitle, color = BlinkMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp, bottom = 14.dp))
        content()
    }
}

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
