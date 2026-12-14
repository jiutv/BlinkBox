package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 首页玻璃顶栏：站点名 + 添加站点 + 搜索 */
@Composable
fun BlinkTopBar(
    name: String,
    onNameClick: () -> Unit,
    onNameLongClick: () -> Unit,
    onAddSite: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    val theme = LocalBlinkTheme.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
            .height(BlinkComponent.TouchTarget),
        shape = BlinkShapes.Capsule
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BlinkComponent.TouchTarget)
                .padding(start = BlinkDimens.Space16, end = BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onNameClick),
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
                        .padding(start = BlinkDimens.Space2)
                        .size(BlinkComponent.IconGlyph)
                )
            }
            Box(
                modifier = Modifier
                    .size(BlinkComponent.IconTile)
                    .clip(BlinkShapes.Capsule)
                    .background(theme.accent.copy(alpha = BlinkDimens.TagAlpha))
                    .clickable(onClick = onAddSite),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    color = theme.accent,
                    style = typography.headline
                )
            }
            Box(
                modifier = Modifier
                    .size(BlinkComponent.IconTile)
                    .clip(BlinkShapes.Capsule)
                    .clickable(onClick = onSearch),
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
}

private const val HERO_MASK_START = 0.18f
private const val HERO_MASK_END = 0.86f
private val HeroCorner = RoundedCornerShape(BlinkComponent.CardRadius)

/** 首页 Hero 大图：海报 + 底部渐变遮罩 + 今日推荐 + 标题 + 操作 */
@Composable
fun HomeHero(
    video: Movie.Video,
    onPlay: () -> Unit,
    onDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BlinkComponent.HeroHeight)
            .clip(HeroCorner)
            .background(BlinkColors.Card)
    ) {
        PosterImage(
            url = video.pic,
            label = video.name,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = PosterCornerRadius
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            HERO_MASK_START to Color.Transparent,
                            HERO_MASK_END to BlinkColors.Background.copy(alpha = 0.92f),
                            1f to BlinkColors.Background
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(BlinkDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            Tag(text = "今日推荐", highlighted = true)
            Text(
                text = video.name.orEmpty(),
                color = BlinkColors.TextPrimary,
                style = typography.hero,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    video.note.takeIf { it.isNotEmpty() },
                    video.year.takeIf { it > 0 }?.toString(),
                    video.area
                ).joinToString(" · "),
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)) {
                BlinkButton(
                    text = "播放",
                    onClick = onPlay,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = BlinkDimens.Space20,
                        vertical = BlinkDimens.Space8
                    )
                )
                BlinkButton(
                    text = "详情",
                    onClick = onDetail,
                    style = BlinkButtonStyle.Ghost,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = BlinkDimens.Space20,
                        vertical = BlinkDimens.Space8
                    )
                )
            }
        }
    }
}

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
            cornerRadius = BlinkShapes.Radius8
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
            .navigationBarsPadding()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
    ) {
        content()
    }
}

internal val HeroEdgePadding = 16.dp
