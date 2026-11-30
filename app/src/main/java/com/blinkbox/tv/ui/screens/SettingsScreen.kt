package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.GlassPanel
import com.blinkbox.tv.ui.components.PillButton
import com.blinkbox.tv.ui.components.TagChip
import com.blinkbox.tv.ui.theme.AccentPalette
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    state: AppUiState,
    accent: Color,
    onApplyConfig: (String) -> Unit,
    onUseDemo: () -> Unit,
    onAccentChange: (Int) -> Unit,
    onGlassCommit: (Float) -> Unit,
    onAmbientChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val versionName = remember {
        @Suppress("DEPRECATION")
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }

    var configUrl by remember(state.settings.configUrl) { mutableStateOf(state.settings.configUrl) }
    var glass by remember(state.settings.glassStrength) { mutableFloatStateOf(state.settings.glassStrength) }
    val configFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { configFocus.requestFocus() }
    }

    val playableSites = state.config?.remoteSites.orEmpty().size
    val totalSites = state.config?.sites.orEmpty().size

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, bottom = 56.dp),
    ) {
        Text(
            text = "设置",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "自定义内容源与界面质感",
            color = Color.White.copy(alpha = 0.42f),
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(20.dp))

        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
        ) {
            Column {
                SectionTitle("内容源", "支持标准 TVBox JSON 配置（type 0 / 1 的 Web API 站点）")
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = configUrl,
                    onValueChange = { configUrl = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(configFocus),
                    singleLine = true,
                    placeholder = {
                        Text(
                            "https://example.com/tvbox.json",
                            color = Color.White.copy(alpha = 0.3f),
                            fontSize = 14.sp,
                        )
                    },
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        cursorColor = accent,
                    ),
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        text = "保存并加载",
                        onClick = { onApplyConfig(configUrl) },
                        accent = accent,
                        primary = true,
                        icon = Icons.Rounded.Refresh,
                    )
                    PillButton(
                        text = "使用演示数据",
                        onClick = onUseDemo,
                        accent = accent,
                        primary = false,
                        icon = Icons.Rounded.PlayArrow,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "当前站点：$totalSites 个（可播放 $playableSites 个） · " +
                        "配置留空时使用内置演示源",
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
        ) {
            Column {
                SectionTitle("外观", "毛玻璃强度与氛围光效会实时生效")
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "强调色",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentPalette.forEachIndexed { index, color ->
                        TagChip(
                            text = if (index == state.settings.accentIndex) "已选 ${index + 1}" else "配色 ${index + 1}",
                            selected = index == state.settings.accentIndex,
                            accent = color,
                            onClick = { onAccentChange(index) },
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "毛玻璃强度",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Slider(
                    value = glass,
                    onValueChange = { glass = it },
                    onValueChangeFinished = { onGlassCommit(glass) },
                    valueRange = 0.2f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "氛围流光",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "背景光晕缓慢流动，低性能设备可关闭",
                            color = Color.White.copy(alpha = 0.4f),
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = state.settings.ambientMotion,
                        onCheckedChange = onAmbientChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF06121F),
                            checkedTrackColor = accent,
                            uncheckedThumbColor = Color.White.copy(alpha = 0.6f),
                            uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                        ),
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
        ) {
            Column {
                SectionTitle("关于 BlinkBox", "毛玻璃影视聚合客户端")
                Spacer(Modifier.height(14.dp))
                InfoRow("版本", versionName)
                InfoRow("包名", "com.blinkbox.tv")
                InfoRow("构建", "GitHub Actions 自动打包发布")
                InfoRow("说明", "仅聚合用户自行配置的公开接口，不提供内容存储")
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.width(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "当前配置加载正常",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(subtitle, color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 5.dp)) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 13.sp,
            modifier = Modifier.width(64.dp),
        )
        Text(value, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
    }
}
