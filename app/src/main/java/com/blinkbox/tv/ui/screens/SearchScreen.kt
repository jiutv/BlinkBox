package com.blinkbox.tv.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.AggregatedHit
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.SourcePhase
import com.blinkbox.tv.ui.SearchUiState
import com.blinkbox.tv.ui.SearchViewMode
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    sites: List<SiteConfig>,
    enabledSources: Set<String>?,
    onToggleSource: (String) -> Unit,
    onResetSources: () -> Unit,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectSource: (String?) -> Unit,
    onViewMode: (SearchViewMode) -> Unit,
    onExactOnly: (Boolean) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var query by remember { mutableStateOf(state.keyword) }
    var sourcesExpanded by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val searchableSites = remember(sites) {
        sites.filter { it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider) }
    }
    val selectedCount = enabledSources
        ?.let { keys -> searchableSites.count { it.key in keys } }
        ?: searchableSites.size

    fun submit(text: String) {
        val target = text.trim()
        if (target.isBlank()) return
        query = target
        onSearch(target)
    }

    // 外部（豆瓣 msearch）跳过来时，自动同步关键词
    LaunchedEffect(state.keyword) {
        if (state.keyword.isNotBlank()) query = state.keyword
    }

    LaunchedEffect(Unit) {
        runCatching { fieldFocus.requestFocus() }
    }

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(BlinkTheme.colors.overlay.copy(alpha = 0.06f))
                    .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.12f), CircleShape)
                    .combinedClickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onBack,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "返回",
                    tint = BlinkTheme.colors.text,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(BlinkTheme.colors.overlay.copy(alpha = 0.07f))
                    .border(
                        1.dp,
                        if (query.isNotBlank()) {
                            accent.primary.copy(alpha = 0.5f)
                        } else {
                            BlinkTheme.colors.overlay.copy(alpha = 0.16f)
                        },
                        RoundedCornerShape(26.dp),
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = BlinkTheme.colors.muted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        BasicTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                onQueryChange(it)
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = BlinkTheme.colors.text, fontSize = 16.sp),
                            cursorBrush = SolidColor(accent.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(fieldFocus),
                        )
                        if (query.isBlank()) {
                            Text("想看点什么？", color = BlinkTheme.colors.muted, fontSize = 16.sp)
                        }
                    }
                    if (query.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = BlinkTheme.colors.muted,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .combinedClickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    query = ""
                                    onQueryChange("")
                                },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            // ── 搜索源紧凑开关（替代原来的"搜索"按钮） ──
            Row(
                Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        if (selectedCount == searchableSites.size) {
                            BlinkTheme.colors.overlay.copy(alpha = 0.06f)
                        } else {
                            accent.primary.copy(alpha = 0.15f)
                        },
                    )
                    .border(
                        1.dp,
                        if (selectedCount == searchableSites.size) {
                            BlinkTheme.colors.overlay.copy(alpha = 0.12f)
                        } else {
                            accent.primary.copy(alpha = 0.5f)
                        },
                        RoundedCornerShape(20.dp),
                    )
                    .combinedClickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { sourcesExpanded = !sourcesExpanded },
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FilterList,
                    contentDescription = null,
                    tint = if (selectedCount == searchableSites.size) BlinkTheme.colors.text.copy(alpha = 0.7f) else accent.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "$selectedCount/${searchableSites.size}",
                    color = if (selectedCount == searchableSites.size) BlinkTheme.colors.text.copy(alpha = 0.8f) else accent.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    imageVector = if (sourcesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (sourcesExpanded) "收起" else "展开",
                    tint = BlinkTheme.colors.muted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        // ── 展开式搜索源面板（搜索/结果状态都能调） ──
        AnimatedVisibility(
            visible = sourcesExpanded && searchableSites.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            Column(Modifier.padding(top = 10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(BlinkTheme.colors.overlay.copy(alpha = 0.04f))
                        .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.07f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "搜索源",
                        color = BlinkTheme.colors.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "$selectedCount/${searchableSites.size}",
                        color = BlinkTheme.colors.muted,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (selectedCount == searchableSites.size) "全选" else "全选",
                        color = accent.primary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = onResetSources,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                FlowRow(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    searchableSites.forEach { site ->
                        SourceToggleChip(
                            text = site.name,
                            selected = enabledSources == null || site.key in enabledSources,
                            onClick = { onToggleSource(site.key) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        val showResults = query.trim().isNotEmpty() && query.trim() == state.keyword
        if (showResults) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                ResultsPanel(
                    state = state,
                    onSelectSource = onSelectSource,
                    onViewMode = onViewMode,
                    onExactOnly = onExactOnly,
                    onRetry = { submit(state.keyword) },
                    onOpenDetail = onOpenDetail,
                )
            }
        } else {
            IdleContent(
                modifier = Modifier.fillMaxWidth().weight(1f),
                history = state.history,
                hot = state.hot,
                suggestions = state.suggestions,
                query = query.trim(),
                sites = searchableSites,
                enabledSources = enabledSources,
                onToggleSource = onToggleSource,
                onResetSources = onResetSources,
                onSearch = { submit(it) },
                onRemoveHistory = onRemoveHistory,
                onClearHistory = onClearHistory,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun IdleContent(
    history: List<String>,
    hot: List<String>,
    suggestions: List<String>,
    query: String,
    sites: List<SiteConfig>,
    enabledSources: Set<String>?,
    onToggleSource: (String) -> Unit,
    onResetSources: () -> Unit,
    onSearch: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(
        modifier.verticalScroll(rememberScrollState()),
    ) {
        if (history.isNotEmpty()) {
            SectionCard {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "搜索历史",
                        color = BlinkTheme.colors.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "清空",
                        color = BlinkTheme.colors.muted,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = onClearHistory,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                FlowRow(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    history.forEach { word ->
                        WordChip(
                            text = word,
                            onClick = { onSearch(word) },
                            onLongClick = { onRemoveHistory(word) },
                        )
                    }
                }
            }
        }

        SectionCard(Modifier.padding(top = if (history.isEmpty()) 0.dp else 12.dp)) {
            when {
                suggestions.isNotEmpty() -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    suggestions.forEach { word ->
                        WordChip(text = word, onClick = { onSearch(word) })
                    }
                }

                hot.isNotEmpty() -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "热门搜索",
                            color = BlinkTheme.colors.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("豆瓣实时热门", color = BlinkTheme.colors.muted, fontSize = 11.sp)
                    }
                    Column(Modifier.padding(top = 6.dp)) {
                        hot.take(12).chunked(2).forEachIndexed { rowIndex, pair ->
                            Row(Modifier.fillMaxWidth()) {
                                pair.forEachIndexed { colIndex, title ->
                                    val rank = rowIndex * 2 + colIndex + 1
                                    Row(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .combinedClickable(
                                                indication = null,
                                                interactionSource = remember { MutableInteractionSource() },
                                                onClick = { onSearch(title) },
                                            )
                                            .padding(vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = rank.toString(),
                                            color = if (rank <= 3) accent.primary else BlinkTheme.colors.muted,
                                            fontSize = 13.sp,
                                            fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.width(22.dp),
                                        )
                                        Text(
                                            text = title,
                                            color = BlinkTheme.colors.text,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                else -> Text(
                    text = if (query.isNotBlank()) "按搜索键搜索“$query”" else "输入片名开始搜索",
                    color = BlinkTheme.colors.muted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ResultsPanel(
    state: SearchUiState,
    onSelectSource: (String?) -> Unit,
    onViewMode: (SearchViewMode) -> Unit,
    onExactOnly: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
) {
    val accent = LocalAccent.current
    val selected = state.selectedSource
    val doneSources = state.sources.filter { it.phase == SourcePhase.Done && it.count > 0 }
    val baseHits = if (selected == null) {
        state.hits
    } else {
        state.hits.filter { hit -> hit.hits.any { it.siteKey == selected } }
    }
    val visibleHits = if (state.exactOnly) {
        val target = normalizedTitle(state.keyword)
        baseHits.filter { normalizedTitle(it.name) == target }
    } else {
        baseHits
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "“${state.keyword}”",
                    color = BlinkTheme.colors.text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append("${visibleHits.size} 部 · ${doneSources.size} 个源")
                        when {
                            state.running -> append(
                                " · 扫描中 ${state.finishedSites}/${state.totalSites}",
                            )
                            state.sources.isNotEmpty() -> {
                                append(" · 已扫描 ${state.totalSites} 个源")
                                val failed = state.sources.count { it.phase == SourcePhase.Failed }
                                if (failed > 0) append(" · $failed 个无响应")
                            }
                        }
                    },
                    color = if (state.running) accent.primary else BlinkTheme.colors.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(BlinkTheme.colors.overlay.copy(alpha = 0.06f))
                    .padding(3.dp),
            ) {
                ToggleItem("精确", state.exactOnly) { onExactOnly(!state.exactOnly) }
            }
            Spacer(Modifier.width(6.dp))
            ViewModeToggle(selected = state.viewMode, onSelect = onViewMode)
        }

        if (doneSources.size > 1 || selected != null) {
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item(key = "all") {
                    SourceFilterChip(
                        text = "全部",
                        count = state.hits.size,
                        selected = selected == null,
                        onClick = { onSelectSource(null) },
                    )
                }
                items(doneSources, key = { it.siteKey }) { source ->
                    SourceFilterChip(
                        text = source.siteName,
                        count = source.count,
                        selected = selected == source.siteKey,
                        onClick = {
                            onSelectSource(if (selected == source.siteKey) null else source.siteKey)
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(Modifier.fillMaxSize()) {
            when {
                state.hits.isEmpty() && state.running -> {
                    CircularProgressIndicator(
                        color = accent.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                state.error != null && state.hits.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.error.orEmpty(), color = BlinkTheme.colors.muted, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        GhostButton(text = "重试", onClick = onRetry)
                    }
                }

                state.hits.isEmpty() && state.finished -> {
                    Text(
                        text = "“${state.keyword}” 没有找到结果",
                        color = BlinkTheme.colors.muted,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                visibleHits.isEmpty() && state.exactOnly -> {
                    Text(
                        text = "没有与“${state.keyword}”完全一致的结果，关闭「精确」查看全部",
                        color = BlinkTheme.colors.muted,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp),
                    )
                }

                state.viewMode == SearchViewMode.BySource -> {
                    SourceSections(
                        state = state,
                        hits = visibleHits,
                        selectedSource = selected,
                        onOpenDetail = onOpenDetail,
                    )
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp, top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        gridItems(visibleHits, key = { it.key }) { hit ->
                            val item = selected
                                ?.let { key -> hit.hits.firstOrNull { it.siteKey == key }?.item }
                                ?: hit.best
                            AggregateCard(
                                hit = hit,
                                preferredSource = selected,
                                onClick = { onOpenDetail(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceSections(
    state: SearchUiState,
    hits: List<AggregatedHit>,
    selectedSource: String?,
    onOpenDetail: (MediaItem) -> Unit,
) {
    val groups = state.sources
        .filter { it.phase == SourcePhase.Done && it.count > 0 }
        .filter { selectedSource == null || it.siteKey == selectedSource }
        .map { source ->
            SourceGroup(
                key = source.siteKey,
                name = source.siteName,
                items = hits.mapNotNull { hit ->
                    hit.hits.firstOrNull { it.siteKey == source.siteKey }?.item
                },
            )
        }
        .filter { it.items.isNotEmpty() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(groups, key = { it.key }) { group ->
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = group.name,
                        color = BlinkTheme.colors.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${group.items.size} 部", color = BlinkTheme.colors.muted, fontSize = 11.sp)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(group.items, key = { it.siteKey + it.id }) { item ->
                        MediaCard(
                            item = item,
                            modifier = Modifier.width(112.dp),
                            onClick = { onOpenDetail(item) },
                        )
                    }
                }
            }
        }
    }
}

private data class SourceGroup(
    val key: String,
    val name: String,
    val items: List<MediaItem>,
)

@Composable
private fun AggregateCard(
    hit: AggregatedHit,
    preferredSource: String?,
    onClick: () -> Unit,
) {
    val item = preferredSource
        ?.let { key -> hit.hits.firstOrNull { it.siteKey == key }?.item }
        ?: hit.best
    val label = preferredSource
        ?.let { key -> hit.hits.firstOrNull { it.siteKey == key }?.siteName }
        ?: "${hit.sourceCount} 个源 · ${hit.siteNames}"
    Column(Modifier.width(140.dp)) {
        MediaCard(item = item, onClick = onClick)
        Text(
            text = label,
            color = BlinkTheme.colors.muted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
    }
}

@Composable
private fun ViewModeToggle(
    selected: SearchViewMode,
    onSelect: (SearchViewMode) -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(BlinkTheme.colors.overlay.copy(alpha = 0.06f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        ToggleItem("聚合", selected == SearchViewMode.Aggregated) {
            onSelect(SearchViewMode.Aggregated)
        }
        ToggleItem("分源", selected == SearchViewMode.BySource) {
            onSelect(SearchViewMode.BySource)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToggleItem(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) accent.primary.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkTheme.colors.muted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceFilterChip(
    text: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) accent.primary.copy(alpha = 0.12f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f))
            .border(
                1.dp,
                if (selected) accent.primary.copy(alpha = 0.65f) else BlinkTheme.colors.overlay.copy(alpha = 0.10f),
                RoundedCornerShape(15.dp),
            )
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkTheme.colors.text.copy(alpha = 0.8f),
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = count.toString(),
            color = if (selected) accent.primary.copy(alpha = 0.8f) else BlinkTheme.colors.muted,
            fontSize = 10.sp,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WordChip(
    text: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(140),
        label = "wordChip",
    )
    Box(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(if (pressed) BlinkTheme.colors.overlay.copy(alpha = 0.15f) else BlinkTheme.colors.overlay.copy(alpha = 0.05f))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = BlinkTheme.colors.text.copy(alpha = if (pressed) 1f else 0.78f),
            fontSize = 12.sp,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceToggleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (selected) accent.primary.copy(alpha = 0.14f) else BlinkTheme.colors.overlay.copy(alpha = 0.04f),
            )
            .border(
                1.dp,
                if (selected) accent.primary.copy(alpha = 0.55f) else BlinkTheme.colors.overlay.copy(alpha = 0.10f),
                RoundedCornerShape(15.dp),
            )
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (selected) accent.primary else BlinkTheme.colors.muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val TITLE_PUNCTUATION = Regex("[\\s\\p{Punct}·，。！？：；、“”‘’（）【】《》]+")

/** 片名归一化：忽略大小写、空格和常见中英文标点，用于「精确」匹配。 */
private fun normalizedTitle(raw: String): String =
    raw.lowercase().replace(TITLE_PUNCTUATION, "")

@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(BlinkTheme.colors.overlay.copy(alpha = 0.04f))
            .border(1.dp, BlinkTheme.colors.overlay.copy(alpha = 0.07f), RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}
