package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/**
 * 分区卡片：图标 + 标题 + 右侧可选操作，内容由调用方填充。
 *
 * 搜索的历史/热搜、设置分组、详情页信息块等都可以复用，
 * 统一卡片圆角与内边距，避免各页面各写一套。
 */
@Composable
fun BlinkSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
            .clip(BlinkShapes.Card)
            .background(BlinkColors.Card)
            .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space12)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = BlinkColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.body.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.weight(1f)
            )
            trailing?.invoke()
        }
        content()
    }
}
