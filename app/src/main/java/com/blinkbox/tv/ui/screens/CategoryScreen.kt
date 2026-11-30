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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.AppScreen
import com.blinkbox.tv.ui.AppUiState
import com.blinkbox.tv.ui.components.LoadingPane
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.components.MessagePane
import com.blinkbox.tv.ui.components.PillButton
import kotlinx.coroutines.delay

@Composable
fun CategoryScreen(
    state: AppUiState,
    screen: AppScreen.Category,
    accent: Color,
    onItem: (MediaItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(state.categoryItems) {
        if (state.categoryItems.isNotEmpty()) {
            delay(120)
            runCatching { firstFocus.requestFocus() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 40.dp, end = 40.dp, top = 6.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = screen.typeName,
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "${state.categoryItems.size} 部内容",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 13.sp,
            )
        }

        when {
            state.categoryLoading -> LoadingPane("正在加载分类…")
            state.categoryItems.isEmpty() && state.categoryError != null -> MessagePane(
                title = "分类加载失败",
                subtitle = state.categoryError,
                actionText = "重试",
                onAction = onRetry,
            )
            state.categoryItems.isEmpty() -> MessagePane(
                title = "暂无内容",
                subtitle = "该分类下还没有影片，换个分类看看吧。",
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(
                    items = state.categoryItems,
                    key = { _, item -> item.siteKey + "#" + item.id },
                ) { index, item ->
                    MediaCard(
                        item = item,
                        accent = accent,
                        onClick = { onItem(item) },
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = if (index == 0) firstFocus else null,
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.categoryLoadingMore -> CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.height(28.dp),
                            )
                            state.categoryHasMore -> PillButton(
                                text = "加载更多",
                                onClick = onLoadMore,
                                accent = accent,
                                primary = false,
                            )
                            else -> Text(
                                text = "已经到底啦",
                                color = Color.White.copy(alpha = 0.35f),
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
