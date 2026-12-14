package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/**
 * 全站统一影视卡片：3:4 封面、16dp 圆角、左上角标、11sp 标题、按压缩放、可叠加进度。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VodPosterCard(
    pic: String?,
    title: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    note: String? = null,
    progress: Float = 0f,
    selected: Boolean = false,
    deleteMode: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    val showProgress = theme.showProgressOnCard && progress > 0f
    Column(
        modifier = modifier
            .pressScale(interaction)
            .clip(PosterCorner)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        verticalArrangement = Arrangement.spacedBy(BlinkComponent.CardTitleGap)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PosterAspectRatio)
                .clip(PosterCorner)
                .background(BlinkColors.Card)
        ) {
            PosterImage(
                url = pic,
                label = title,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = PosterCornerRadius
            )
            if (!badge.isNullOrEmpty()) {
                Tag(
                    text = badge,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(BlinkDimens.Space8)
                )
            }
            if (deleteMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BlinkColors.Scrim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_delete),
                        contentDescription = null,
                        tint = BlinkColors.TextPrimary,
                        modifier = Modifier.size(BlinkComponent.IconRow)
                    )
                }
            }
            if (selected && !deleteMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BlinkColors.SelectedDock)
                        .border(BlinkComponent.BorderWidth, theme.accent, PosterCorner)
                )
            }
            if (showProgress) {
                BlinkProgressBar(
                    progress = progress,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                )
            }
        }
        if (!note.isNullOrEmpty()) {
            Text(
                text = note,
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = title.orEmpty(),
            color = BlinkColors.TextPrimary,
            style = typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 影视唯一标识：用于列表稳定 key，避免增删项整屏闪烁 */
fun vodKey(id: String?, sourceKey: String?, name: String?, pic: String?): String {
    val key = listOf(id.orEmpty(), sourceKey.orEmpty()).joinToString("_")
    return if (key.any { it.isLetterOrDigit() }) key else "${name.orEmpty()}_${pic.orEmpty()}"
}
