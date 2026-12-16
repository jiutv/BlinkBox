package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/**
 * 通用影视卡片：封面 + 角标 + 备注 + 标题，支持删除模式。
 * 供历史记录、收藏夹等网格页复用；图片按卡片像素尺寸请求。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VodGridCard(
    pic: String?,
    title: String?,
    badge: String? = null,
    /** 角标是否贴右上角（默认左上角） */
    badgeAtEnd: Boolean = false,
    /** 叠加在封面底部的说明文字（如来源站点） */
    overlayCaption: String? = null,
    note: String? = null,
    deleteMode: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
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
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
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
                        .align(if (badgeAtEnd) Alignment.TopEnd else Alignment.TopStart)
                        .padding(BlinkDimens.Space8)
                )
            }
            if (!overlayCaption.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x00000000), Color(0xB3000000))
                            )
                        )
                        .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                ) {
                    Text(
                        text = overlayCaption,
                        color = BlinkColors.TextPrimary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
        }
        if (!note.isNullOrEmpty()) {
            Text(
                text = note,
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = BlinkDimens.Space2)
            )
        }
        if (!title.isNullOrEmpty()) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = BlinkDimens.Space2)
            )
        }
    }
}
