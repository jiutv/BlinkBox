package com.blinkbox.tv.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.PillButton
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    state: AppUiState,
    accent: Color,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onItem: (MediaItem) -> Unit,
) {
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(140)
        runCatching { searchFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = "搜索",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocus),
                    singleLine = true,
                    placeholder = {
                        Text(
                            "输入片名、演员或关键词",
                            color = Color.White.copy(alpha = 0.35f),
                            fontSize = 14.sp,
                        )
                    },
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        cursorColor = accent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                )
                Spacer(Modifier.width(12.dp))
                PillButton(
                    text = "搜索",
                    onClick = onSearch,
                    accent = accent,
                    primary = true,
                    icon = Icons.Rounded.Search,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "会在当前配置的站点中同时检索，结果会自动去重。",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 12.sp,
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(top = 18.dp),
        ) {
            when {
                state.searching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                    )
                }
                !state.searchPerformed -> MessagePane(
                    title = "搜索影视内容",
                    subtitle = "使用遥控器方向键聚焦输入框，按确认键调出键盘输入关键词。",
                )
                state.searchResults.isEmpty() -> MessagePane(
                    title = "没有找到相关内容",
                    subtitle = "换个关键词试试，或在设置中更换配置源。",
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.searchResults, key = { it.siteKey + "#" + it.id }) { item ->
                        MediaCard(
                            item = item,
                            accent = accent,
                            onClick = { onItem(item) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
