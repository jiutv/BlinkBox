package com.blinkbox.tv.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.ui.UiState
import com.blinkbox.tv.ui.theme.AccentPalettes
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.Harmony
import com.blinkbox.tv.ui.theme.LocalAccent
import com.blinkbox.tv.ui.theme.buildPalette
import com.blinkbox.tv.ui.theme.hueDegrees
import com.blinkbox.tv.ui.theme.hueToColor
import com.blinkbox.tv.ui.theme.toColorSafe
import com.blinkbox.tv.ui.theme.toHexString

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: UiState,
    onSaveConfig: (String) -> Unit,
    onSelectConfigLine: (String) -> Unit,
    onReloadConfig: () -> Unit,
    onRollbackConfig: () -> Unit,
    onSaveWallpaper: (String) -> Unit,
    onAccent: (Int) -> Unit,
    onCustomAccentPrimary: (String) -> Unit,
    onCustomHarmony: (String) -> Unit,
    onGlass: (Float) -> Unit,
    onMotion: (Boolean) -> Unit,
    onDoh: (Boolean) -> Unit,
    onFilterAds: (Boolean) -> Unit,
    onPlayerKernel: (String) -> Unit,
    onPlayerTheme: (String) -> Unit,
    diagnostics: List<String>,
    onClearDiagnostics: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    expandConfig: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val context = LocalContext.current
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
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
    ) {
        // ── 顶部用户 Banner ──────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(BlinkTheme.colors.overlay.copy(alpha = 0.045f))
                .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(accent.primary.copy(alpha = 0.22f))
                    .border(1.5.dp, accent.primary.copy(alpha = 0.5f), RoundedCornerShape(23.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("我的", color = BlinkTheme.colors.text, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(
                    text = "BlinkBox · 影视聚合客户端",
                    color = BlinkTheme.colors.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(top = 8.dp)) {
                    MiniStat("收藏", "${state.favorites.size}")
                    MiniStat("历史", "${state.history.size}")
                    MiniStat("站点", "${state.sites.size}")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ── 接口配置 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Cloud,
            iconTint = Color(0xFF60A5FA),
            title = "接口配置",
            subtitle = buildString {
                append(if (configUrl.isBlank()) "尚未配置" else configUrl.substringAfterLast('/').ifBlank { configUrl })
                if (state.hasRollback) append("  ·  可回滚")
            },
            initiallyExpanded = expandConfig,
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
                Text("正在加载配置…", color = BlinkTheme.colors.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
            }
            if (!state.configMessage.isNullOrBlank()) {
                Text(
                    text = state.configMessage.orEmpty(),
                    color = BlinkTheme.colors.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            if (state.lastGoodAt > 0L) {
                Text(
                    text = "上次成功：${formatTime(state.lastGoodAt)}",
                    color = BlinkTheme.colors.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (state.config.depotLines.size > 1) {
                Text(
                    text = "配置线路",
                    color = BlinkTheme.colors.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.config.depotLines.forEach { line ->
                        ChoiceChip(
                            text = line.name.take(16),
                            selected = line.url == state.config.activeLineUrl,
                            onClick = { onSelectConfigLine(line.url) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("DoH 加密解析", color = BlinkTheme.colors.text, fontSize = 12.sp)
                    Text(
                        text = "使用配置中的 doh 服务器解析域名",
                        color = BlinkTheme.colors.muted,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                ChoiceChip(
                    text = if (state.settings.dohEnabled) "已开启" else "已关闭",
                    selected = state.settings.dohEnabled,
                    onClick = { onDoh(!state.settings.dohEnabled) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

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

        Spacer(Modifier.height(8.dp))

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

        Spacer(Modifier.height(16.dp))

        // ── 播放内核 ─────────────────────────────────────────────
        SectionTitle("播放")
        Spacer(Modifier.height(8.dp))

        val kernelOptions = remember {
            listOf(
                "EXO_FFMPEG" to "Media3 + FFmpeg（格式最全，推荐）",
                "EXO_DEFAULT" to "Media3 · 硬解优先",
                "EXO_HARDWARE" to "Media3 · 纯硬解",
                "EXO_SOFTWARE" to "Media3 · 纯软解",
                "MEDIA_PLAYER" to "系统 MediaPlayer",
            )
        }
        val currentKernel = state.settings.playerKernel.ifBlank { "EXO_FFMPEG" }
        val currentKernelLabel = kernelOptions.firstOrNull { it.first == currentKernel }?.second ?: kernelOptions.first().second
        var kernelExpanded by remember { mutableStateOf(false) }

        Box {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BlinkTheme.colors.overlay.copy(alpha = 0.045f))
                    .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .clickable { kernelExpanded = !kernelExpanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "播放内核",
                        color = BlinkTheme.colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = currentKernelLabel,
                        color = BlinkTheme.colors.muted,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (kernelExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = BlinkTheme.colors.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (kernelExpanded) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 54.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BlinkTheme.colors.surface)
                        .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                        .padding(vertical = 4.dp),
                ) {
                    kernelOptions.forEach { (key, label) ->
                        val selected = key == currentKernel
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPlayerKernel(key)
                                    kernelExpanded = false
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) accent.primary else BlinkTheme.colors.text,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = accent.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (key != kernelOptions.last().first) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .height(0.5.dp)
                                    .background(BlinkTheme.colors.overlay.copy(alpha = 0.08f)),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // 视觉设置分组标题
        SectionTitle("外观")
        Spacer(Modifier.height(8.dp))

        // ── 全局主题（浅色 / 深色 / 跟随系统），所有页面统一跟随 ────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.AutoAwesome,
            iconTint = Color(0xFFF59E0B),
            title = "主题模式",
            subtitle = when (state.settings.playerTheme) {
                "DARK" -> "深色 · 云金"
                "AUTO" -> "跟随系统"
                else -> "浅色 · 云金"
            },
            initiallyExpanded = true,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUTO" to "自动", "LIGHT" to "浅色", "DARK" to "深色").forEach { (key, label) ->
                    ChoiceChip(label, state.settings.playerTheme == key) {
                        onPlayerTheme(key)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        // ── 主题色（预设 + 自定义 Harmony） ──────────────────────────────────────
        val isCustom = state.settings.useCustomAccent
        val currentHarmonyName = try {
            com.blinkbox.tv.ui.theme.Harmony.valueOf(state.settings.customHarmony).label
        } catch (_: Exception) { "同色调" }
        SettingCardExpandable(
            icon = Icons.Rounded.Palette,
            iconTint = Color(0xFFA78BFA),
            title = "主题色",
            subtitle = if (isCustom) {
                "自定义 · $currentHarmonyName"
            } else {
                "预设 · ${AccentPalettes.getOrNull(state.settings.accentIndex)?.name ?: "默认"}"
            },
        ) {
            // ── 预设 12 个渐变色块 ──
            Text("预设色板", color = BlinkTheme.colors.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AccentPalettes.forEachIndexed { index, palette ->
                    val sel = !isCustom && index == state.settings.accentIndex
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.gradient())
                            .border(
                                width = if (sel) 2.5.dp else 1.dp,
                                color = if (sel) BlinkTheme.colors.text else BlinkTheme.colors.overlay.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { onAccent(index) },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // ── 自定义色卡：横向色相滑杆（拨动 → 自动衍生色板） ──
            Text("自定义色卡（拨动横线 → 自动衍生色板）", color = BlinkTheme.colors.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
            val customBase = state.settings.customPrimaryHex?.toColorSafe() ?: accent.primary
            var draggingHue by remember { mutableStateOf<Float?>(null) }
            val sliderHue = draggingHue ?: customBase.hueDegrees()
            val previewBase = if (draggingHue != null) hueToColor(sliderHue) else customBase
            val previewHarmony = try {
                Harmony.valueOf(state.settings.customHarmony)
            } catch (_: Exception) {
                Harmony.MONO
            }
            val previewPalette = previewBase.buildPalette(previewHarmony)
            HueSlider(
                hue = sliderHue,
                onHue = { draggingHue = it },
                onCommit = { h ->
                    draggingHue = null
                    onCustomAccentPrimary(hueToColor(h).toHexString())
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .width(72.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(previewPalette.gradient())
                        .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.22f), RoundedCornerShape(14.dp)),
                )
                Column {
                    Text(
                        text = previewBase.toHexString(),
                        color = BlinkTheme.colors.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${previewHarmony.label} 衍生",
                        color = BlinkTheme.colors.muted,
                        fontSize = 10.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (isCustom) "已启用" else "拨动启用",
                    color = if (isCustom) accent.primary else BlinkTheme.colors.muted,
                    fontSize = 10.sp,
                )
            }

            if (isCustom) {
                Spacer(Modifier.height(16.dp))
                // ── Harmony 4 选 1 ──
                Text("Harmony 调和模式", color = BlinkTheme.colors.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                val harmonies = com.blinkbox.tv.ui.theme.Harmony.values()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    harmonies.forEach { h ->
                        val sel = state.settings.customHarmony == h.name
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (sel) accent.primary.copy(alpha = 0.22f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f),
                                )
                                .border(
                                    1.dp,
                                    if (sel) accent.primary.copy(alpha = 0.65f) else BlinkTheme.colors.overlay.copy(alpha = 0.1f),
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable { onCustomHarmony(h.name) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = h.label,
                                color = if (sel) accent.primary else BlinkTheme.colors.text.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = harmonyHint(state.settings.customHarmony),
                    color = BlinkTheme.colors.muted.copy(alpha = 0.7f),
                    fontSize = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0.35f to "轻盈", 0.65f to "标准", 0.9f to "厚重").forEach { (value, label) ->
                    StrengthPill(
                        text = label,
                        selected = kotlin.math.abs(state.settings.glassStrength - value) < 0.05f,
                        modifier = Modifier.weight(1f),
                        onClick = { onGlass(value) },
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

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

        Spacer(Modifier.height(8.dp))

        // ── 过滤广告 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.Block,
            iconTint = Color(0xFF38BDF8),
            title = "过滤广告",
            subtitle = if (state.settings.filterAds) {
                "自动清理 m3u8 中的广告分片"
            } else {
                "已关闭，按原始播放列表播放"
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip("开启", state.settings.filterAds) { onFilterAds(true) }
                ChoiceChip("关闭", !state.settings.filterAds) { onFilterAds(false) }
            }
        }

        Spacer(Modifier.height(16.dp))

        // 数据分组标题
        SectionTitle("数据")
        Spacer(Modifier.height(8.dp))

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

        Spacer(Modifier.height(8.dp))

        // ── 诊断 ──────────────────────────────────────
        SettingCardExpandable(
            icon = Icons.Rounded.BugReport,
            iconTint = Color(0xFFF87171),
            title = "诊断日志",
            subtitle = "最近 8 条网络与加载记录",
        ) {
            if (diagnostics.isEmpty()) {
                Text("暂无日志", color = BlinkTheme.colors.muted, fontSize = 11.sp)
            } else {
                diagnostics.takeLast(8).forEach { line ->
                    Text(
                        text = line,
                        color = BlinkTheme.colors.muted,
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
                    val text = diagnostics.joinToString("\n")
                    if (text.isBlank()) {
                        Toast.makeText(context, "没有可复制的日志", Toast.LENGTH_SHORT).show()
                        return@GhostButton
                    }
                    // 优先用系统 ClipboardManager —— Compose LocalClipboardManager 在某些 TV 设备模拟器上
                    // 可能不真正写入系统剪贴板，导致"复制了但粘贴不出来"。系统 ClipboardManager 是硬兜底。
                    runCatching {
                        val sysClip = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        sysClip?.setPrimaryClip(ClipData.newPlainText("BlinkBox 诊断日志", text))
                    }
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(context, "已复制 ${diagnostics.size} 条日志", Toast.LENGTH_SHORT).show()
                }
                GhostButton(text = "清空日志") { onClearDiagnostics() }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = "BlinkBox  ·  收藏 ${state.favorites.size} 部  ·  历史 ${state.history.size} 条  ·  可用站点 ${state.sites.size}",
            color = BlinkTheme.colors.muted,
            fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 16.dp),
        )
    }
}

// ── 顶部 banner 里的小数字统计 ──────────────────────────────────────
@Composable
private fun MiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, color = BlinkTheme.colors.text, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(label, color = BlinkTheme.colors.muted, fontSize = 9.sp)
    }
}

// ── 分组标题 ──────────────────────────────────────
@Composable
private fun SectionTitle(text: String) {
    Text(text, color = BlinkTheme.colors.muted, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
}

// ── 带图标的可展开卡片 ──────────────────────────────────────
@Composable
private fun SettingCardExpandable(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = tween(140), label = "sett",
    )
    var expanded by remember { mutableStateOf(initiallyExpanded) }

    Column(
        Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .background(BlinkTheme.colors.overlay.copy(alpha = if (pressed) 0.07f else 0.04f))
            .border(
                1.dp,
                if (pressed) accent.primary.copy(alpha = 0.45f) else BlinkTheme.colors.overlay.copy(alpha = 0.08f),
                RoundedCornerShape(16.dp),
            )
            .clickable(interactionSource = interaction, indication = null) { expanded = !expanded }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 彩色图标块（圆角 14dp，跟全局体系对齐）
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconTint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }

            // 标题 + 副标题
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = BlinkTheme.colors.text, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Text(subtitle, color = BlinkTheme.colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Icon(
                imageVector = Icons.Rounded.ArrowForwardIos,
                contentDescription = if (expanded) "收起" else "展开",
                tint = if (pressed) accent.primary else BlinkTheme.colors.muted,
                modifier = Modifier.size(11.dp),
            )
        }

        // 展开内容
        if (expanded) {
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

// ── 输入框（带一键粘贴） ──────────────────────────────────────
@Composable
private fun InputRow(value: String, placeholder: String, onChange: (String) -> Unit) {
    val accent = LocalAccent.current
    val clipboard = LocalClipboardManager.current
    val clipText = clipboard.getText()?.text?.trim().orEmpty()
    Box(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = BlinkTheme.colors.text, fontSize = 12.sp),
                    cursorBrush = SolidColor(accent.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (value.isBlank()) {
                    Text(
                        text = placeholder,
                        color = BlinkTheme.colors.muted.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (clipText.isNotBlank() && clipText != value) {
                Text(
                    text = "粘贴",
                    color = accent.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent.primary.copy(alpha = 0.16f))
                        .clickable { onChange(clipText) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

// ── 横向色相滑杆（自定义色卡） ──────────────────────────────────────
@Composable
private fun HueSlider(
    hue: Float,
    onHue: (Float) -> Unit,
    onCommit: (Float) -> Unit,
) {
    val hueColors = remember { (0..360 step 30).map { hueToColor(it.toFloat(), 0.82f, 0.55f) } }
    var width by remember { mutableStateOf(1f) }
    var pendingHue by remember { mutableStateOf(hue) }
    val fraction = ((hue % 360f) + 360f) % 360f / 360f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pendingHue = (down.position.x / width).coerceIn(0f, 1f) * 360f
                    onHue(pendingHue)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        pendingHue = (change.position.x / width).coerceIn(0f, 1f) * 360f
                        onHue(pendingHue)
                        change.consume()
                    }
                    onCommit(pendingHue)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.horizontalGradient(hueColors))
                .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.16f), RoundedCornerShape(6.dp)),
        )
        Box(
            Modifier
                .offset(x = (maxWidth - 6.dp) * fraction)
                .width(6.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White)
                .border(1.dp, Color.Black.copy(alpha = 0.35f), RoundedCornerShape(3.dp)),
        )
    }
}

// ── 选择 chip ──────────────────────────────────────
@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.primary.copy(alpha = 0.22f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f),
            )
            .border(
                1.dp,
                if (selected) accent.primary else BlinkTheme.colors.overlay.copy(alpha = 0.1f),
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(text, color = if (selected) accent.primary else BlinkTheme.colors.muted, fontSize = 12.sp)
    }
}

// ── 等宽胶囊（毛玻璃强度左右胶囊） ──────────────────────────────────────
@Composable
private fun StrengthPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (selected) accent.primary.copy(alpha = 0.18f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f))
            .border(
                1.dp,
                if (selected) accent.primary.copy(alpha = 0.65f) else BlinkTheme.colors.overlay.copy(alpha = 0.08f),
                RoundedCornerShape(17.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkTheme.colors.muted,
            fontSize = 12.sp,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
        )
    }
}

private fun formatTime(timestamp: Long): String {
    if (timestamp <= 0L) return "—"
    return runCatching {
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(timestamp))
    }.getOrDefault("—")
}

// Harmony 模式说明
private fun harmonyHint(name: String): String = when (name) {
    "MONO"        -> "主色与次色同色相，仅调整明暗 — AVBox 默认风格"
    "ANALOGOUS"   -> "次色沿主色偏移 30°，相邻色和谐过渡"
    "COMPLEMENT"  -> "次色为 180° 对面互补色，撞色张力"
    "TRIADIC"     -> "次色偏移 120° 三角色，三角和谐"
    else -> ""
}
