package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.DramaSites

/**
 * 短剧源配置弹窗（借鉴 webhtv 的 ShortDramaSourceDialog）：
 * 关键词规则（匹配站点 key/name） + 站点勾选启用/禁用
 */
@Composable
fun DramaSourceDialog(
    sites: List<SourceBean>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    var rulesText by remember { mutableStateOf(DramaSites.rulesText()) }
    var enabledMap by remember {
        mutableStateOf(sites.associate { it.key to DramaSites.isEnabled(it.key, it.name) })
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlinkColors.Overlay, BlinkShapes.Dialog)
                .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, BlinkShapes.Dialog)
                .padding(BlinkDimens.Space20),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            Text(
                text = "短剧源",
                color = BlinkColors.TextPrimary,
                style = typography.body.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "站点名或 Key 包含关键词即视为短剧源（; 分隔），也可在下方手动勾选",
                color = BlinkColors.TextSecondary,
                style = typography.caption
            )
            OutlinedTextField(
                value = rulesText,
                onValueChange = { rulesText = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = typography.caption,
                label = { Text("关键词规则", style = typography.caption) }
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                sites.forEach { site ->
                    val checked = enabledMap[site.key] == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { enabledMap = enabledMap + (site.key to !checked) }
                            .padding(vertical = BlinkDimens.Space2),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { enabledMap = enabledMap + (site.key to it) },
                            colors = CheckboxDefaults.colors(checkedColor = BlinkColors.Brand)
                        )
                        Text(
                            text = site.name,
                            color = BlinkColors.TextPrimary,
                            style = typography.caption,
                            modifier = Modifier.padding(start = BlinkDimens.Space8)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkButton(
                    text = "恢复默认",
                    onClick = {
                        DramaSites.resetDefault()
                        rulesText = DramaSites.rulesText()
                        enabledMap = sites.associate { it.key to DramaSites.isEnabled(it.key, it.name) }
                    },
                    style = BlinkButtonStyle.Text,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                BlinkButton(
                    text = "取消",
                    onClick = onDismiss,
                    style = BlinkButtonStyle.Text,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                BlinkButton(
                    text = "保存",
                    onClick = {
                        val rules = rulesText.split(';', ',', '，', '；', '\n')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        val enabled = sites.filter { enabledMap[it.key] == true }.map { it.key }
                        val disabled = sites.filter { enabledMap[it.key] != true }.map { it.key }
                        DramaSites.save(rules, enabled, disabled)
                        onSaved()
                        onDismiss()
                    },
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space20,
                        vertical = BlinkDimens.Space8
                    )
                )
            }
        }
    }
}
