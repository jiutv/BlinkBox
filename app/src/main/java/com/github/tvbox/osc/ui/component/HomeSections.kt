package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.PosterPalette
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import kotlinx.coroutines.delay

/** 首页站点选择胶囊：站点名 + 下拉箭头，长按刷新分类 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SitePill(
    name: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    GlassSurface(
        modifier = modifier.height(BlinkComponent.TouchTarget),
        shape = BlinkShapes.Capsule
    ) {
        Row(
            modifier = Modifier
                .height(BlinkComponent.TouchTarget)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = BlinkDimens.Space16),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                color = BlinkColors.TextPrimary,
                style = typography.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                painter = painterResource(id = R.drawable.icon_chevron_down),
                contentDescription = "选择站点",
                tint = BlinkColors.TextSecondary,
                modifier = Modifier
                    .padding(start = BlinkDimens.Space4)
                    .size(BlinkComponent.IconGlyph)
            )
        }
    }
}

/** 首页搜索入口：独立圆形玻璃按钮 */
@Composable
fun SearchFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassSurface(
        modifier = modifier.size(BlinkComponent.TouchTarget),
        shape = BlinkShapes.Capsule
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.icon_search),
                contentDescription = "搜索",
                tint = BlinkColors.TextPrimary,
                modifier = Modifier.size(BlinkComponent.IconGlyph)
            )
        }
    }
}

private val HeroCorner = RoundedCornerShape(BlinkComponent.CardRadius)

data class ContinueItem(
    val pic: String?,
    val title: String,
    val progressText: String,
    val progress: Float,
    val onClick: () -> Unit
)

/** 继续观看：最近一条历史，无历史不占位 */
@Composable
fun ContinueWatchingCard(
    item: ContinueItem,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HeroCorner)
            .background(BlinkColors.Card)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = item.onClick)
            .padding(BlinkDimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
    ) {
        PosterImage(
            url = item.pic,
            label = item.title,
            modifier = Modifier
                .size(BlinkComponent.ContinueCoverWidth, BlinkComponent.ContinueCoverHeight),
            cornerRadius = BlinkDimens.Space8
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
        ) {
            Text(
                text = item.title,
                color = BlinkColors.TextPrimary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.progressText,
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                maxLines = 1
            )
            BlinkProgressBar(progress = item.progress)
        }
        Icon(
            painter = painterResource(id = R.drawable.icon_play),
            contentDescription = null,
            tint = BlinkColors.TextSecondary,
            modifier = Modifier.size(BlinkComponent.IconGlyph)
        )
    }
}

/** 无站点引导卡：去配置 / 从文件导入 */
@Composable
fun AddSiteGuideCard(
    onConfig: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(HeroCorner)
            .background(BlinkColors.Card)
            .padding(BlinkDimens.Space20),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
    ) {
        Text(
            text = "还没有配置站点",
            color = BlinkColors.TextPrimary,
            style = typography.headline
        )
        Text(
            text = "添加一个站点后即可浏览影片，也可以从本地文件导入配置",
            color = BlinkColors.TextSecondary,
            style = typography.sub
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)) {
            BlinkButton(text = "去配置", onClick = onConfig)
            BlinkButton(
                text = "从文件导入",
                onClick = onImport,
                style = BlinkButtonStyle.Ghost
            )
        }
        Spacer(modifier = Modifier.height(BlinkDimens.Space4))
    }
}

/** 首页底部悬浮 Dock 容器 */
@Composable
fun HomeDockWrapper(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
    ) {
        content()
    }
}

internal val HeroEdgePadding = 16.dp

private const val BANNER_TOP_SCRIM_END = 0.20f

/** 底部渐隐起点：与页面底色同色，长距离过渡让海报和下方内容无缝衔接 */
private const val BANNER_FADE_START = 0.45f

/** 首页轮播 banner：全宽贴边、底部渐隐到页面底色、标题居中、圆点指示器 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeBannerCarousel(
    videos: List<Movie.Video>,
    onOpen: (Movie.Video) -> Unit,
    modifier: Modifier = Modifier,
    pageBg: Color = BlinkColors.Background,
    onAmbientChange: (Color?) -> Unit = {}
) {
    if (videos.isEmpty()) return
    val typography = LocalBlinkTypography.current
    val motion = LocalBlinkTheme.current.motion
    val pagerState = rememberPagerState()
    val currentVideo = videos.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentVideo?.pic) {
        onAmbientChange(PosterPalette.accent(currentVideo?.pic))
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bannerHeight = (LocalConfiguration.current.screenHeightDp * 0.54f)
        .dp
        .coerceIn(320.dp, 520.dp) + statusTop
    if (videos.size > 1 && motion.level != 2) {
        LaunchedEffect(pagerState, videos.size) {
            while (true) {
                delay(BlinkComponent.BannerIntervalMs)
                if (!pagerState.isScrollInProgress) {
                    pagerState.animateScrollToPage((pagerState.currentPage + 1) % videos.size)
                }
            }
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(bannerHeight)
    ) {
        HorizontalPager(
            pageCount = videos.size,
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val video = videos[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onOpen(video) }
            ) {
                PosterImage(
                    url = video.pic,
                    label = video.name,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = BlinkComponent.BannerCorner
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to BlinkColors.Scrim.copy(alpha = 0.55f),
                                    BANNER_TOP_SCRIM_END to Color.Transparent,
                                    BANNER_FADE_START to Color.Transparent,
                                    0.55f to pageBg.copy(alpha = 0.22f),
                                    0.65f to pageBg.copy(alpha = 0.47f),
                                    0.75f to pageBg.copy(alpha = 0.70f),
                                    0.85f to pageBg.copy(alpha = 0.90f),
                                    0.93f to pageBg.copy(alpha = 0.97f),
                                    1f to pageBg
                                )
                            )
                        )
                )
                // 评分/备注角标：封面右上角（避开顶部站点胶囊与搜索按钮）
                val noteText = video.note?.takeIf { it.isNotEmpty() }
                if (noteText != null) {
                    Tag(
                        text = noteText,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 60.dp + statusTop, end = BlinkDimens.PageHorizontal)
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = BlinkDimens.PageHorizontal,
                            end = BlinkDimens.PageHorizontal,
                            bottom = BlinkDimens.Space24
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = video.name.orEmpty(),
                        color = BlinkColors.TextPrimary,
                        style = typography.hero,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        video.year.takeIf { it > 0 }?.toString(),
                        video.area
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            color = BlinkColors.TextSecondary,
                            style = typography.sub.copy(color = BlinkColors.TextSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = BlinkDimens.Space4)
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = BlinkDimens.Space8),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
        ) {
            repeat(videos.size) { index ->
                val active = pagerState.currentPage == index
                Box(
                    modifier = Modifier
                        .height(BlinkComponent.BannerDotHeight)
                        .width(
                            if (active) BlinkComponent.BannerDotActiveWidth else BlinkComponent.BannerDot
                        )
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.TextPrimary.copy(alpha = if (active) 0.95f else 0.35f))
                )
            }
        }
    }
}
