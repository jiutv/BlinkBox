package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R

/**
 * 网格页通用头：标题 + 删除提示 + 删除/清空按钮。
 */
@Composable
fun GridPageHeader(
    title: String,
    deleteMode: Boolean,
    deleteTip: String,
    onToggleDelete: () -> Unit,
    onClearClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 50.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.weight(1f))
        if (deleteMode) {
            Text(
                text = deleteTip,
                color = Color(0xBBFFFFFF),
                fontSize = 24.sp,
                modifier = Modifier.padding(end = 10.dp)
            )
        }
        IconButton(onClick = onToggleDelete) {
            Icon(
                painter = painterResource(id = R.drawable.icon_delete),
                contentDescription = "删除模式",
                tint = if (deleteMode) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
        IconButton(onClick = onClearClick) {
            Icon(
                painter = painterResource(id = R.drawable.icon_clear),
                contentDescription = "清空",
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
fun EmptyTip(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = Color(0xBBFFFFFF), fontSize = 26.sp)
    }
}
