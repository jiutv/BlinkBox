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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.blinkbox.tv.BuildConfig
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.GlassPanel
import com.blinkbox.tv.ui.theme.AccentPalettes
import com.blinkbox.tv.ui.theme.LocalAccent

@Composable
fun SettingsScreen(
    state: AppUiState,
    onApplyConfig: (String) -> Unit,
    onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
    onClearHistory: () -> Unit,
    onClearFavorites: () -> Unit,
) {
    val accent = LocalAccent.current
    var configUrl by remember(state.settings.configUrl) { mutableStateOf(state.settings.configUrl) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text("设置", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Text("内容源", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.demoMode) "当前为内置演示数据" else "当前站点：${state.site?.name ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = configUrl,
                    onValueChange = { configUrl = it },
                    singleLine = true,
                    placeholder = { Text("https://example.com/tvbox.json", color = Color.White.copy(alpha = 0.35f)) },
                    textStyle = TextStyle(color = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        cursorColor = accent.primary,
                        focusedContainerColor = Color.White.copy(alpha = 0.06f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionPill("保存并加载", primary = true) { onApplyConfig(configUrl) }
                    ActionPill("恢复演示数据", primary = false) {
                        configUrl = ""
                        onApplyConfig("")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "填写标准 TVBox 配置地址（支持 type 0/1 的 Web API 站点），保存后自动拉取并解析。",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.42f),
                )
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Text("外观", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.height(10.dp))
                Text("主题色", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.65f))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentPalettes.forEachIndexed { index, palette ->
                        val selected = index == state.settings.accentIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) palette.primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.04f))
                                .clickable { onSettingsChange { it.copy(accentIndex = index) } }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .background(palette.primary, CircleShape),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = palette.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("毛玻璃浓度", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.65f))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("轻盈" to 0.35f, "标准" to 0.65f, "浓郁" to 0.9f).forEach { (label, value) ->
                        val selected = kotlin.math.abs(state.settings.glassStrength - value) < 0.01f
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color(0xFF06070C) else Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) accent.primary else Color.White.copy(alpha = 0.06f))
                                .clickable { onSettingsChange { it.copy(glassStrength = value) } }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("环境光晕动效", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        Text(
                            text = "背景光晕随主题色缓慢呼吸",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.45f),
                        )
                    }
                    Switch(
                        checked = state.settings.ambientMotion,
                        onCheckedChange = { checked ->
                            onSettingsChange { it.copy(ambientMotion = checked) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF06070C),
                            checkedTrackColor = accent.primary,
                        ),
                    )
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Text("数据管理", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "收藏 ${state.favorites.size} 部 · 观看历史 ${state.history.size} 条",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionPill("清空收藏", primary = false, onClick = onClearFavorites)
                    ActionPill("清空历史", primary = false, onClick = onClearHistory)
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Text("关于", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "BlinkBox v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "毛玻璃风格的影视聚合客户端，支持 TVBox 配置源、多线路播放、直播频道、收藏与观看历史。",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.45f),
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (primary) Color(0xFF06070C) else Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) accent.primary else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}
