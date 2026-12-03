package com.blinkbox.tv.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class GestureMode { Undecided, Seek, Brightness, Volume }

/**
 * 横屏视频手势层：
 *  - 左半屏上下滑 = 亮度
 *  - 右半屏上下滑 = 音量
 *  - 左右滑 = 快进/快退（90 秒满屏，松手提交）
 *  - 双击左/右 = 快退/快进 10 秒
 *  - 单击 = 切换控制栏
 */
@Composable
fun PlayerGestureLayer(
    enabled: Boolean,
    isLive: Boolean,
    durationMs: Int,
    positionMs: Int,
    accent: Color,
    onInteraction: () -> Unit,
    onSingleTap: () -> Unit,
    onSeek: (Int) -> Unit,
    onPlayPause: () -> Unit = {},
    onSpeedBoost: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val audio = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val currentPos by rememberUpdatedState(positionMs)
    val currentDuration by rememberUpdatedState(durationMs)

    var hudText by remember { mutableStateOf("") }
    var hudProgress by remember { mutableFloatStateOf(-1f) }
    var hudVisible by remember { mutableStateOf(false) }
    var hudTick by remember { mutableIntStateOf(0) }

    // 连续拖动时不断重置倒计时，停手 900ms 后隐藏
    LaunchedEffect(hudTick) {
        if (hudTick == 0) return@LaunchedEffect
        hudVisible = true
        delay(900)
        hudVisible = false
    }

    fun showHud(text: String, progress: Float = -1f) {
        hudText = text
        hudProgress = progress
        hudTick += 1
    }

    // 离开播放页时恢复系统亮度
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = -1f
                window.attributes = attrs
            }
        }
    }

    Box(
        modifier
            .pointerInput(enabled, isLive) {
                if (!enabled) return@pointerInput
                var mode = GestureMode.Undecided
                var startX = 0f
                var accX = 0f
                var accY = 0f
                var basePos = 0
                var startBrightness = 0.5f
                var startVolume = 0
                var maxVolume = 1
                var seekTarget = 0
                var layerW = 1f
                var layerH = 1f

                detectDragGestures(
                    onDragStart = { offset ->
                        onInteraction()
                        mode = GestureMode.Undecided
                        startX = offset.x
                        accX = 0f
                        accY = 0f
                        layerW = size.width.toFloat().coerceAtLeast(1f)
                        layerH = size.height.toFloat().coerceAtLeast(1f)
                        basePos = currentPos
                        seekTarget = currentPos
                        startBrightness = activity?.window?.attributes?.screenBrightness
                            ?.takeIf { it >= 0f } ?: 0.5f
                        audio?.let {
                            maxVolume = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            startVolume = it.getStreamVolume(AudioManager.STREAM_MUSIC)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accX += dragAmount.x
                        accY += dragAmount.y
                        if (mode == GestureMode.Undecided && (abs(accX) > 12f || abs(accY) > 12f)) {
                            mode = when {
                                abs(accX) > abs(accY) && !isLive -> GestureMode.Seek
                                abs(accX) > abs(accY) -> GestureMode.Undecided
                                startX < layerW / 2f -> GestureMode.Brightness
                                else -> GestureMode.Volume
                            }
                        }
                        when (mode) {
                            GestureMode.Seek -> {
                                val duration = currentDuration
                                if (duration > 0) {
                                    val deltaMs = (accX / layerW * 90_000f).roundToInt()
                                    seekTarget = (basePos + deltaMs).coerceIn(0, duration)
                                    val sign = if (deltaMs >= 0) "+" else ""
                                    showHud(
                                        "${formatHudTime(seekTarget)}  $sign${deltaMs / 1000}s",
                                        seekTarget.toFloat() / duration,
                                    )
                                }
                            }

                            GestureMode.Brightness -> {
                                val value = (startBrightness - accY / layerH * 0.9f)
                                    .coerceIn(0.02f, 1f)
                                applyBrightness(activity, value)
                                showHud("亮度 ${(value * 100).roundToInt()}%", value)
                            }

                            GestureMode.Volume -> {
                                val delta = (-accY / layerH * maxVolume).roundToInt()
                                val value = (startVolume + delta).coerceIn(0, maxVolume)
                                audio?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                                showHud(
                                    "音量 ${(value * 100f / maxVolume).roundToInt()}%",
                                    value.toFloat() / maxVolume,
                                )
                            }

                            GestureMode.Undecided -> Unit
                        }
                    },
                    onDragEnd = {
                        if (mode == GestureMode.Seek) onSeek(seekTarget)
                        mode = GestureMode.Undecided
                    },
                    onDragCancel = { mode = GestureMode.Undecided },
                )
            }
            .pointerInput(enabled, isLive) {
                if (!enabled) return@pointerInput
                var boosting = false
                detectTapGestures(
                    onTap = { onSingleTap() },
                    // 长按 → 临时 3x 倍速，松手恢复
                    onLongPress = {
                        boosting = true
                        onInteraction()
                        showHud("3x 倍速播放中")
                        onSpeedBoost(true)
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (boosting) {
                            boosting = false
                            onSpeedBoost(false)
                            showHud("恢复常速")
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!isLive) {
                            val third = size.width / 3f
                            val duration = currentDuration
                            when {
                                // 左侧 1/3：快退 10 秒
                                offset.x < third -> {
                                    if (duration > 0) {
                                        val target = (currentPos - 10_000).coerceIn(0, duration)
                                        onSeek(target)
                                        showHud("快退 10 秒")
                                    }
                                }
                                // 右侧 1/3：快进 10 秒
                                offset.x > third * 2 -> {
                                    if (duration > 0) {
                                        val target = (currentPos + 10_000).coerceIn(0, duration)
                                        onSeek(target)
                                        showHud("快进 10 秒")
                                    }
                                }
                                // 中间 1/3：播放/暂停
                                else -> {
                                    onInteraction()
                                    onPlayPause()
                                    showHud("播放 / 暂停")
                                }
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(160)),
        ) {
            Column(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = hudText,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (hudProgress in 0f..1f) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .width(150.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(hudProgress)
                                .fillMaxHeight()
                                .background(accent),
                        )
                    }
                }
            }
        }
    }
}

private fun applyBrightness(activity: Activity?, value: Float) {
    val window = activity?.window ?: return
    val attrs = window.attributes
    attrs.screenBrightness = value
    window.attributes = attrs
}

private fun formatHudTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}

private fun Context.findHostActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
