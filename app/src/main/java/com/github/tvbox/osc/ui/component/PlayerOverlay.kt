package com.github.tvbox.osc.ui.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.controller.BaseController
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.doikki.videoplayer.player.VideoView
import kotlin.math.abs

/**
 * 播放器 Compose 覆盖层：手势、锁屏与沉浸式。
 *
 * 只调用 [VideoView] 与 [BaseController] 已有 API，不改播放内核。
 * 原生控制条可见时覆盖层不消费触摸，保证选集/倍速/弹幕等既有按钮可用；
 * 控制条隐藏时由本层接管单击（唤出控制条）、双击（暂停/播放）与滑动
 * （左半屏亮度、右半屏音量、横滑进度）。
 */
@Composable
fun PlayerOverlay(
    videoViewProvider: () -> VideoView<*>?,
    controllerProvider: () -> BaseController?,
    previewModeProvider: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var controllerVisible by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var inPreview by remember { mutableStateOf(previewModeProvider()) }
    var hint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val controller = controllerProvider()
            val visible = controller?.isShowing == true
            val isLocked = controller?.isLocked == true
            if (visible != controllerVisible) controllerVisible = visible
            if (isLocked != locked) locked = isLocked
            val preview = previewModeProvider()
            if (preview != inPreview) inPreview = preview
            delay(200L)
        }
    }

    // 沉浸式：控制条隐藏时收起系统栏，唤出控制条时短暂显示
    LaunchedEffect(controllerVisible, inPreview, locked) {
        val window = activity?.window ?: return@LaunchedEffect
        if (inPreview) return@LaunchedEffect
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        if (controllerVisible) {
            insets.show(WindowInsetsCompat.Type.systemBars())
            delay(1800L)
            if (controllerProvider()?.isShowing != true) {
                insets.hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            insets.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun lockPlayback() {
        val controller = controllerProvider() ?: return
        controller.setLocked(true)
        controller.hide()
        locked = true
        hint = null
    }

    val gestureActive = !locked && !controllerVisible

    Box(modifier = modifier.fillMaxSize()) {
        if (gestureActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { controllerProvider()?.show() },
                            onDoubleTap = {
                                val videoView = videoViewProvider() ?: return@detectTapGestures
                                if (videoView.isPlaying) videoView.pause() else videoView.start()
                                controllerProvider()?.show()
                            },
                            onLongPress = { lockPlayback() }
                        )
                    }
                    .pointerInput(Unit) {
                        var orientation = 0
                        var accumulatedX = 0f
                        var accumulatedY = 0f
                        var startPosition = 0
                        var duration = 0
                        var targetPosition = 0
                        var baseBrightness = 0f
                        var baseVolume = 0
                        var maxVolume = 1
                        var leftHalf = true
                        detectDragGestures(
                            onDragStart = { offset ->
                                orientation = 0
                                accumulatedX = 0f
                                accumulatedY = 0f
                                val videoView = videoViewProvider()
                                startPosition = videoView?.currentPosition ?: 0
                                duration = videoView?.duration ?: 0
                                targetPosition = startPosition
                                baseBrightness = currentBrightness(activity)
                                baseVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                maxVolume = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1)
                                    .coerceAtLeast(1)
                                leftHalf = offset.x < size.width / 2f
                            },
                            onDragEnd = {
                                if (orientation == 1 && duration > 0) {
                                    videoViewProvider()?.seekTo(targetPosition.toLong())
                                }
                                hint = null
                            },
                            onDragCancel = { hint = null },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumulatedX += dragAmount.x
                                accumulatedY += dragAmount.y
                                val slop = 12.dp.toPx()
                                if (orientation == 0) {
                                    if (abs(accumulatedX) > slop || abs(accumulatedY) > slop) {
                                        orientation = if (abs(accumulatedX) >= abs(accumulatedY)) 1 else 2
                                    }
                                }
                                when (orientation) {
                                    1 -> if (duration > 0) {
                                        val delta = (accumulatedX / size.width * 300_000f).toInt()
                                        targetPosition = (startPosition + delta).coerceIn(0, duration)
                                        hint = "${formatTime(targetPosition)} / ${formatTime(duration)}"
                                    }
                                    2 -> {
                                        val ratio = -accumulatedY / size.height
                                        if (leftHalf) {
                                            val value = (baseBrightness + ratio).coerceIn(0.05f, 1f)
                                            applyBrightness(activity, value)
                                            hint = "亮度 ${(value * 100).toInt()}%"
                                        } else {
                                            val value = (baseVolume + ratio * maxVolume)
                                                .toInt()
                                                .coerceIn(0, maxVolume)
                                            audioManager?.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                value,
                                                0
                                            )
                                            hint = "音量 ${(value * 100 / maxVolume)}%"
                                        }
                                    }
                                }
                            }
                        )
                    }
            )
        }

        if (locked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            var pressed = true
                            while (pressed) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                                pressed = event.changes.any { it.pressed }
                            }
                        }
                    }
            )
        }

        if (controllerVisible || locked) {
            LockButton(
                locked = locked,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = BlinkDimens.Space12),
                onClick = {
                    if (locked) {
                        controllerProvider()?.setLocked(false)
                        locked = false
                        controllerProvider()?.show()
                    } else {
                        lockPlayback()
                    }
                }
            )
        }

        if (hint != null) {
            GestureHint(
                text = hint.orEmpty(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = BlinkDimens.Space24)
            )
        }

        if (locked) {
            val typography = LocalBlinkTypography.current
            Text(
                text = "已锁定 · 点击左侧解锁",
                color = BlinkColors.TextSecondary,
                style = typography.sub,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = BlinkDimens.Space32)
                    .background(BlinkColors.Glass, BlinkShapes.Capsule)
                    .padding(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space4
                    )
            )
        }
    }
}

@Composable
private fun LockButton(
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val icon: Painter = painterResource(
        id = if (locked) R.drawable.icon_unlock else R.drawable.icon_lock
    )
    GlassSurface(
        modifier = modifier
            .size(BlinkComponent.TouchTarget)
            .clickable(onClick = onClick),
        shape = BlinkShapes.Capsule
    ) {
        Icon(
            painter = icon,
            contentDescription = if (locked) "解锁" else "锁定",
            tint = if (locked) theme.accent else BlinkColors.TextPrimary,
            modifier = Modifier
                .align(Alignment.Center)
                .size(BlinkComponent.IconGlyph)
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun currentBrightness(activity: Activity?): Float {
    activity ?: return 0.5f
    val override = activity.window.attributes.screenBrightness
    if (override >= 0f) return override.coerceIn(0.05f, 1f)
    val system = try {
        Settings.System.getInt(
            activity.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS
        ) / 255f
    } catch (e: Exception) {
        0.5f
    }
    return system.coerceIn(0.05f, 1f)
}

private fun applyBrightness(activity: Activity?, value: Float) {
    activity ?: return
    val attributes = activity.window.attributes
    attributes.screenBrightness = value.coerceIn(0.05f, 1f)
    activity.window.attributes = attributes
}

private fun formatTime(milliseconds: Int): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}
