package com.github.tvbox.osc.ui.component

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.controller.BaseController
import com.github.tvbox.osc.ui.theme.MediaColors as BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.PlayProgressStore
import com.github.tvbox.osc.util.PlayerHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.doikki.videoplayer.player.VideoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 播放器 Compose 覆盖层：手势、锁屏与沉浸式。
 *
 * 只调用 [VideoView] 与 [BaseController] 已有 API，不改播放内核。
 * 原生控制条可见时覆盖层不消费触摸，保证选集/倍速/弹幕等既有按钮可用；
 * 控制条隐藏时由本层接管单击（唤出控制条）、双击（暂停/播放）与滑动
 * （左半屏亮度、右半屏音量、横滑进度）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerOverlay(
    videoViewProvider: () -> VideoView<*>?,
    controllerProvider: () -> BaseController?,
    previewModeProvider: () -> Boolean,
    titleProvider: () -> String = { "" },
    dramaNameProvider: () -> String = { "" },
    /** 当前播放站点名称（显示在标题下方） */
    siteNameProvider: () -> String = { "" },
    /** 当前解析站点名称（空表示直连，非空时在标题下方显示） */
    parseNameProvider: () -> String = { "" },
    /** 当前是否可切换解析站点 */
    parseSelectableProvider: () -> Boolean = { false },
    /** 点击解析信息打开解析站点选择 */
    onShowParse: (() -> Unit)? = null,
    speedProvider: () -> String = { "倍速" },
    onShowEpisodes: () -> Unit = {},
    /** 片头片尾入口：为 null 时不显示 */
    onShowIntroOutro: (() -> Unit)? = null,
    /** 分开的片头 / 片尾入口 */
    onShowIntro: (() -> Unit)? = null,
    onShowOutro: (() -> Unit)? = null,
    /** 投屏入口 */
    onShowCast: (() -> Unit)? = null,
    /** 画中画入口 */
    onShowPip: (() -> Unit)? = null,
    onShowSpeed: () -> Unit = {},
    onRotateToggle: () -> Unit = {},
    onShowMore: () -> Unit = {},
    /** 剧单入口：为 null 时不显示 */
    onShowDramaList: (() -> Unit)? = null,
    /** 当前是否可收藏（短剧） */
    favoriteSupportedProvider: () -> Boolean = { false },
    /** 当前短剧是否已收藏 */
    favoriteProvider: () -> Boolean = { false },
    /** 点击收藏/取消收藏 */
    onToggleFavorite: (() -> Unit)? = null,
    /** 屏显开关（显示时间、网速、分辨率） */
    screenDisplayEnabled: Boolean = false,
    /** 短剧历史入口 */
    onShowDramaHistory: (() -> Unit)? = null,
    /** 短剧收藏列表入口 */
    onShowDramaCollect: (() -> Unit)? = null,
    /** 屏幕中间区域上滑：切换下一集 */
    onSwipeNext: (() -> Unit)? = null,
    /** 屏幕中间区域下滑：切换上一集 */
    onSwipePrevious: (() -> Unit)? = null,
    /** 底栏上一集 / 下一集按钮 */
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    /** 返回按钮：为 null 时默认只收起控制条 */
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var controllerVisible by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var lockButtonVisible by remember { mutableStateOf(false) }
    var inPreview by remember { mutableStateOf(previewModeProvider()) }
    var hint by remember { mutableStateOf<String?>(null) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    var favoriteSupported by remember { mutableStateOf(false) }
    var favorite by remember { mutableStateOf(false) }
    var displayClock by remember { mutableStateOf("") }
    var displayNetSpeed by remember { mutableStateOf("") }
    var displayResolution by remember { mutableStateOf("") }
    val swipeNextState = rememberUpdatedState(onSwipeNext)
    val swipePreviousState = rememberUpdatedState(onSwipePrevious)

    // 锁屏后锁头自动隐藏定时器（3 秒）
    LaunchedEffect(lockButtonVisible) {
        if (!lockButtonVisible) return@LaunchedEffect
        delay(3000L)
        lockButtonVisible = false
    }

    // 提示文字自动消失（双击快进/快退等）
    LaunchedEffect(hint) {
        if (hint == null) return@LaunchedEffect
        delay(900L)
        hint = null
    }

    // 屏显：每秒刷新时间、网速与分辨率
    LaunchedEffect(screenDisplayEnabled, inPreview) {
        if (!screenDisplayEnabled || inPreview) {
            displayClock = ""
            displayNetSpeed = ""
            displayResolution = ""
            return@LaunchedEffect
        }
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (isActive) {
            displayClock = timeFormat.format(Date())
            val videoView = videoViewProvider()
            if (videoView != null) {
                displayNetSpeed = PlayerHelper.getDisplaySpeedBps(videoView.tcpSpeed, true)
                val size = videoView.videoSize
                displayResolution = if (size != null && size.size >= 2 && size[0] > 0 && size[1] > 0) {
                    "${size[0]}X${size[1]}"
                } else {
                    ""
                }
            } else {
                displayNetSpeed = ""
                displayResolution = ""
            }
            delay(1000L)
        }
    }

    // 控制条可见时轮询播放进度，供 Compose 控制层显示
    LaunchedEffect(controllerVisible) {
        if (!controllerVisible) return@LaunchedEffect
        while (isActive) {
            val videoView = videoViewProvider()
            if (videoView != null) {
                duration = videoView.duration.coerceAtLeast(0L)
                if (!dragging) position = videoView.currentPosition.coerceAtLeast(0L)
                playing = videoView.isPlaying
            }
            favoriteSupported = favoriteSupportedProvider()
            if (favoriteSupported) favorite = favoriteProvider()
            delay(400L)
        }
    }

    // 事件驱动：控制条显示/隐藏、锁定状态由控制器即时回调，不再 200ms 轮询
    DisposableEffect(Unit) {
        val controller = controllerProvider()
        val listener = object : BaseController.OnControllerStateListener {
            override fun onVisibilityChanged(visible: Boolean) {
                controllerVisible = visible
            }

            override fun onLockStateChanged(isLocked: Boolean) {
                locked = isLocked
                if (!isLocked) lockButtonVisible = false
            }
        }
        controller?.setOnControllerStateListener(listener)
        // 首次挂载时同步一次当前状态
        controllerVisible = controller?.isShowing == true
        locked = controller?.isLocked == true
        onDispose {
            controller?.setOnControllerStateListener(null)
            (activity as? BaseActivity)?.setKeepSystemBarsVisible(false)
            // 归还窗口亮度，避免退出播放后详情页停留在手势调过的亮度
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = attrs
            }
        }
    }

    // 低频兜底（1s）：预览态切换；以及控制器内部复位（STATE_IDLE 会直接置空锁定状态，不回调）
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1000L)
            val preview = previewModeProvider()
            if (preview != inPreview) inPreview = preview
            val controller = controllerProvider()
            if (controller != null) {
                if (controller.isShowing != controllerVisible) controllerVisible = controller.isShowing
                if (controller.isLocked != locked) locked = controller.isLocked
            }
        }
    }

    // 沉浸式：全屏播放期间始终隐藏系统栏（控制层显示时也不拉起），
    // 避免横屏时状态栏/导航栏盖住右侧倍速、设置、锁屏等按钮；
    // 控件通过 systemBarsIgnoringVisibility 留出安全边距，系统栏被边缘滑出时也不会遮挡。
    LaunchedEffect(controllerVisible, inPreview, locked) {
        val window = activity?.window ?: return@LaunchedEffect
        val base = activity as? BaseActivity
        // 预览态或非沉浸页面不主动隐藏系统栏，避免返回详情页时系统栏闪现
        if (inPreview || (base != null && !base.isImmersiveMode())) return@LaunchedEffect
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        base?.setKeepSystemBarsVisible(false)
        insets.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun lockPlayback() {
        val controller = controllerProvider() ?: return
        controller.setLocked(true)
        controller.hide()
        locked = true
        lockButtonVisible = true  // 锁屏后先显示锁头，3 秒自动隐藏
        hint = null
    }

    /** 双击左/右 1/3 的快退/快进，步长 10 秒 */
    fun seekBy(videoView: VideoView<*>, deltaMs: Long) {
        val total = videoView.duration.coerceAtLeast(0L)
        val target = (videoView.currentPosition + deltaMs)
            .coerceIn(0L, if (total > 0L) total else Long.MAX_VALUE)
        videoView.seekTo(target)
        hint = (if (deltaMs >= 0) "+10s  " else "-10s  ") + PlayProgressStore.formatTime(target)
    }

    val gestureActive = !locked && !controllerVisible

    Box(modifier = modifier.fillMaxSize()) {
        if (gestureActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        // 让出 24dp 边缘给系统返回 / 侧滑手势，避免冲突
                        val edge = 24.dp.toPx()
                        fun isEdge(x: Float) = x < edge || x > size.width - edge
                        detectTapGestures(
                            onTap = { offset ->
                                if (!isEdge(offset.x)) controllerProvider()?.show()
                            },
                            onDoubleTap = { offset ->
                                if (isEdge(offset.x)) return@detectTapGestures
                                val videoView = videoViewProvider() ?: return@detectTapGestures
                                val third = size.width / 3f
                                when {
                                    // 左侧 1/3：快退 10 秒
                                    offset.x < third -> seekBy(videoView, -10_000L)
                                    // 右侧 1/3：快进 10 秒
                                    offset.x > size.width - third -> seekBy(videoView, 10_000L)
                                    // 中间 1/3：播放/暂停
                                    else -> {
                                        if (videoView.isPlaying) videoView.pause() else videoView.start()
                                        controllerProvider()?.show()
                                    }
                                }
                            },
                            onLongPress = { offset ->
                                if (!isEdge(offset.x)) lockPlayback()
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        var orientation = 0
                        var accumulatedX = 0f
                        var accumulatedY = 0f
                        var startPosition = 0L
                        var duration = 0L
                        var targetPosition = 0L
                        var baseBrightness = 0f
                        var baseVolume = 0
                        var maxVolume = 1
                        var brightnessSide = false
                        var volumeSide = false
                        var edgeBlocked = false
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
                                // 只让左右各 1/4 响应纵向手势，中间半屏忽略，避免误触
                                val quarter = size.width / 4f
                                brightnessSide = offset.x < quarter
                                volumeSide = offset.x > size.width - quarter
                                val edge = 24.dp.toPx()
                                edgeBlocked = offset.x < edge || offset.x > size.width - edge
                            },
                            onDragEnd = {
                                if (orientation == 1 && duration > 0) {
                                    videoViewProvider()?.seekTo(targetPosition)
                                } else if (orientation == 3) {
                                    // 中间区域上下滑：上滑下一集、下滑上一集
                                    val threshold = 72.dp.toPx()
                                    if (accumulatedY < -threshold) {
                                        swipeNextState.value?.invoke()
                                    } else if (accumulatedY > threshold) {
                                        swipePreviousState.value?.invoke()
                                    }
                                }
                                hint = null
                            },
                            onDragCancel = { hint = null },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (edgeBlocked) return@detectDragGestures
                                accumulatedX += dragAmount.x
                                accumulatedY += dragAmount.y
                                val slop = 12.dp.toPx()
                                if (orientation == 0) {
                                    if (abs(accumulatedX) > slop || abs(accumulatedY) > slop) {
                                        orientation = when {
                                            abs(accumulatedX) >= abs(accumulatedY) -> 1
                                            brightnessSide || volumeSide -> 2
                                            else -> 3
                                        }
                                    }
                                }
                                when (orientation) {
                                    1 -> if (duration > 0) {
                                        // 满屏横滑 ≈ 总时长的 1/4，并限制在 30s ~ 20min，
                                        // 避免长片（2h+）滑一次只挪几分钟、短片又过于敏感
                                        val span = (duration * 0.25f)
                                            .coerceIn(30_000f, 1_200_000f)
                                        val delta = (accumulatedX / size.width * span).toLong()
                                        targetPosition = (startPosition + delta).coerceIn(0L, duration)
                                        hint = "${PlayProgressStore.formatTime(targetPosition)} / " +
                                            PlayProgressStore.formatTime(duration)
                                    }
                                    2 -> {
                                        val ratio = -accumulatedY / size.height
                                        if (brightnessSide) {
                                            val value = (baseBrightness + ratio).coerceIn(0.05f, 1f)
                                            applyBrightness(activity, value)
                                            hint = "亮度 ${(value * 100).toInt()}%"
                                        } else if (volumeSide) {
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
                                    3 -> {
                                        if (swipeNextState.value != null || swipePreviousState.value != null) {
                                            val threshold = 72.dp.toPx()
                                            hint = when {
                                                accumulatedY < -threshold -> "松手切换下一集"
                                                accumulatedY > threshold -> "松手切换上一集"
                                                else -> "上滑下一集 / 下滑上一集"
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
            )
        }

        if (locked) {
            // 锁屏态：全屏拦截所有触摸事件防穿透，但单击屏幕时显示锁头 3 秒
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            var moved = false
                            var pressed = true
                            while (pressed) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { change ->
                                    if (change.pressed && change.position != down.position) moved = true
                                    change.consume()
                                }
                                pressed = event.changes.any { it.pressed }
                            }
                            if (!moved) lockButtonVisible = true
                        }
                    }
            )
        }

        val screenDisplayText = listOf(displayClock, displayNetSpeed, displayResolution)
            .filter { it.isNotBlank() }
            .joinToString("  ")
        if (screenDisplayEnabled && !inPreview && screenDisplayText.isNotEmpty()) {
            val screenNavRight = WindowInsets.navigationBarsIgnoringVisibility
                .asPaddingValues()
                .calculateRightPadding(LocalLayoutDirection.current)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        end = (if (controllerVisible) BlinkDimens.Space16 else BlinkDimens.Space12) + screenNavRight,
                        top = if (controllerVisible) 76.dp else BlinkDimens.Space12
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = screenDisplayText,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }

        if (controllerVisible && !locked) {
            PlayerOsd(
                title = titleProvider(),
                dramaName = dramaNameProvider(),
                siteName = siteNameProvider(),
                parseName = parseNameProvider(),
                parseSelectable = parseSelectableProvider(),
                onShowParse = onShowParse,
                speedText = speedProvider(),
                playing = playing,
                position = position,
                duration = duration,
                dragging = dragging,
                dragValue = dragValue,
                previewMode = inPreview,
                onDismiss = {
                    controllerProvider()?.hide()
                    Unit
                },
                onBack = onBack,
                onPlayToggle = {
                    val videoView = videoViewProvider()
                    if (videoView != null) {
                        if (videoView.isPlaying) videoView.pause() else videoView.start()
                        playing = videoView.isPlaying
                    }
                },
                onDrag = {
                    dragging = true
                    dragValue = it
                },
                onDragFinished = {
                    val videoView = videoViewProvider()
                    if (videoView != null && duration > 0L) {
                        val target = (dragValue * duration).toLong()
                        videoView.seekTo(target)
                        position = target
                    }
                    dragging = false
                },
                onSpeed = onShowSpeed,
                onEpisodes = onShowEpisodes,
                onIntroOutro = onShowIntroOutro,
                onRotate = onRotateToggle,
                onMore = onShowMore,
                onDramaList = onShowDramaList,
                isDrama = onShowDramaList != null,
                onRewind = { videoViewProvider()?.let { seekBy(it, -10_000L) } },
                onForward = { videoViewProvider()?.let { seekBy(it, 10_000L) } },
                onPrevious = onPrevious,
                onNext = onNext,
                onIntro = onShowIntro,
                onOutro = onShowOutro,
                onCast = onShowCast,
                onPip = onShowPip
            )
        }

        // 锁按钮：未锁屏时控制条可见就显示；已锁屏时 lockButtonVisible 为 true 也显示
        val showLock = if (locked) lockButtonVisible else controllerVisible
        // 收藏按钮：短剧播放时显示在锁头下方（锁屏态不显示）
        val showFavorite = !locked && controllerVisible && favoriteSupported && onToggleFavorite != null
        // 短剧「历史」「收藏」列表快捷入口：位于收藏按钮下方
        val showDramaMenu = !locked && controllerVisible && favoriteSupported &&
            onShowDramaHistory != null && onShowDramaCollect != null
        // 锁头保持原位置；收藏星标与历史/收藏两个入口整体往下挪，避开画面中的人物面部
        val screenHeight = LocalConfiguration.current.screenHeightDp
        val menuOffsetY = when {
            screenHeight >= 760 -> 100.dp
            screenHeight >= 640 -> 64.dp
            else -> 0.dp
        }
        // 有下方三个按钮时锁头需上提保持原先相对位置；只有锁头时（锁屏/普通影片）仍居中
        val lockOffsetY = if (showFavorite || showDramaMenu) (-92).dp else 0.dp
        // 横屏三键导航时右侧导航栏宽度也从右边距里预留，避免系统栏滑出时盖住锁头/收藏按钮
        val navRightInset = WindowInsets.navigationBarsIgnoringVisibility
            .asPaddingValues()
            .calculateRightPadding(LocalLayoutDirection.current)
        if (showLock) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = BlinkDimens.Space12 + navRightInset)
                    .offset(y = lockOffsetY)
            ) {
                LockButton(
                    locked = locked,
                    onClick = {
                        if (locked) {
                            // 点击锁头 → 解锁
                            val controller = controllerProvider() ?: return@LockButton
                            controller.setLocked(false)
                            locked = false
                            lockButtonVisible = false
                            controller.show()
                        } else {
                            // 未锁屏 → 锁定
                            lockPlayback()
                        }
                    }
                )
            }
        }
        if (showFavorite || showDramaMenu) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = BlinkDimens.Space12 + navRightInset)
                    .offset(y = menuOffsetY),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                if (showFavorite) {
                    FavoriteButton(
                        favorite = favorite,
                        onClick = {
                            onToggleFavorite?.invoke()
                            favorite = favoriteProvider()
                        }
                    )
                }
                if (showDramaMenu) {
                    SideLabelButton(
                        iconRes = R.drawable.icon_history,
                        label = "历史",
                        onClick = { onShowDramaHistory?.invoke() }
                    )
                    SideLabelButton(
                        iconRes = R.drawable.icon_collect,
                        label = "收藏",
                        onClick = { onShowDramaCollect?.invoke() }
                    )
                }
            }
        }

        if (hint != null) {
            GestureHint(
                text = hint.orEmpty(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = BlinkDimens.Space24)
            )
        }
    }
}

/** 短剧收藏按钮：与锁头同款玻璃圆形按钮，位于锁头下方 */
@Composable
private fun FavoriteButton(
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(BlinkComponent.TouchTarget)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (favorite) "★" else "☆",
            color = if (favorite) Color(0xFFFFD54F) else Color.White,
            fontSize = 18.sp
        )
    }
}

/** 短剧右侧带文字标签的快捷按钮（历史 / 收藏列表） */
@Composable
private fun SideLabelButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(BlinkComponent.TouchTarget),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(BlinkComponent.IconGlyph)
            )
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun LockButton(
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    // 未锁屏显示解锁图标（提示可锁），已锁屏显示锁上图标（提示已锁）
    val icon: Painter = painterResource(
        id = if (locked) R.drawable.icon_lock else R.drawable.icon_unlock
    )
    Box(
        modifier = modifier
            .size(BlinkComponent.TouchTarget)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = if (locked) "已锁定" else "点击锁定",
            tint = Color.White,
            modifier = Modifier.size(BlinkComponent.IconGlyph)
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

/** 播放器控制层（参考图风格）：顶部栏 + 简洁底部控制条 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerOsd(
    title: String,
    dramaName: String = "",
    siteName: String = "",
    parseName: String = "",
    parseSelectable: Boolean = false,
    onShowParse: (() -> Unit)? = null,
    speedText: String,
    playing: Boolean,
    position: Long,
    duration: Long,
    dragging: Boolean,
    dragValue: Float,
    previewMode: Boolean,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)?,
    onPlayToggle: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragFinished: () -> Unit,
    onSpeed: () -> Unit,
    onEpisodes: () -> Unit,
    onIntroOutro: (() -> Unit)? = null,
    onRotate: () -> Unit,
    onMore: () -> Unit,
    onDramaList: (() -> Unit)? = null,
    isDrama: Boolean = false,
    onRewind: () -> Unit = {},
    onForward: () -> Unit = {},
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onIntro: (() -> Unit)? = null,
    onOutro: (() -> Unit)? = null,
    onCast: (() -> Unit)? = null,
    onPip: (() -> Unit)? = null
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    // 竖屏全屏（短剧常见）屏幕窄，顶栏按钮需要收紧间距
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val progress = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val displayed = if (dragging) (dragValue * duration).toLong() else position
    val metaParts = ArrayList<String>()
    if (siteName.isNotBlank()) metaParts.add("站点：$siteName")
    if (parseName.isNotBlank()) metaParts.add("解析：$parseName")
    val metaText = metaParts.joinToString(" · ")
    val canChangeParse = parseSelectable && onShowParse != null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to BlinkColors.Scrim.copy(alpha = 0.60f),
                        0.30f to Color.Transparent,
                        0.70f to Color.Transparent,
                        1f to BlinkColors.Scrim.copy(alpha = 0.82f)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        // 全屏时右上角按钮上方显示时间与电量
        if (!previewMode) {
            OsdStatusInfo(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(top = 6.dp, end = if (compact) 10.dp else 16.dp)
            )
        }

        // 顶部栏：← 返回 + 标题 + 剧单 / 投屏 / 画中画 / 倍速 / 更多
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                // 预览小窗已位于安全区内，不再叠加状态栏高度；全屏横屏只预留左右安全边距
                .then(
                    if (previewMode) Modifier
                    else Modifier.windowInsetsPadding(
                        WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal)
                    )
                )
                .padding(
                    start = if (compact) BlinkDimens.Space4 else BlinkDimens.Space8,
                    end = if (compact) BlinkDimens.Space4 else BlinkDimens.Space8,
                    top = if (previewMode) BlinkDimens.Space4 else 28.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                if (compact) BlinkDimens.Space2 else BlinkDimens.Space4
            )
        ) {
            // 返回按钮：紧贴片名前方，随控制层一起显示/隐藏
            OsdIconButton(
                iconRes = R.drawable.icon_back,
                desc = "返回",
                onClick = { onBack?.invoke() ?: onDismiss() }
            )
            if (title.isNotEmpty() || metaText.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = if (compact) BlinkDimens.Space4 else BlinkDimens.Space8)
                        .then(
                            if (canChangeParse) {
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onShowParse?.invoke() }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    if (title.isNotEmpty()) {
                        Text(
                            text = title,
                            color = BlinkColors.TextPrimary,
                            style = typography.sub.copy(
                                fontSize = 18.sp,
                                fontWeight = if (isDrama) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (metaText.isNotEmpty()) {
                        Text(
                            text = metaText + if (canChangeParse) "  ▾" else "",
                            color = BlinkColors.TextPrimary.copy(alpha = 0.78f),
                            style = typography.caption.copy(fontSize = if (compact) 11.sp else 12.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            // 剧单入口（短剧流式播放时提供）
            val dramaListAction = onDramaList
            if (dramaListAction != null) {
                OsdTextButton(text = "剧单", compact = compact, onClick = dramaListAction)
            }
            val castAction = onCast
            if (castAction != null) {
                OsdIconButton(
                    iconRes = R.drawable.ic_osd_cast,
                    desc = "投屏",
                    onClick = castAction,
                    iconSize = 22.dp
                )
            }
            val pipAction = onPip
            if (pipAction != null) {
                OsdIconButton(
                    iconRes = R.drawable.ic_osd_pip,
                    desc = "画中画",
                    onClick = pipAction,
                    iconSize = 22.dp
                )
            }
            // 倍速入口：非 1x 时直接显示 "1.5x" 并高亮
            OsdTextButton(
                text = speedText.ifEmpty { "倍速" },
                highlighted = speedText.isNotEmpty() && speedText != "倍速",
                compact = compact,
                onClick = onSpeed
            )
            OsdIconButton(
                iconRes = R.drawable.icon_setting,
                desc = "更多",
                onClick = onMore
            )
        }

        // 底部控制区：时间 / 白色细进度条 / 播放·快退·快进·切集 / 片头尾·选集·旋转
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // 预览态（详情页 16:9 小窗）没有独立沉浸布局，避免被底部导航栏顶起；
                // 播放页始终按导航栏高度留白（不随系统栏显隐变化），避免进度条/选集条跳动
                .then(
                    if (previewMode) Modifier
                    else Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                )
                .padding(
                    start = if (compact) BlinkDimens.Space8 else BlinkDimens.Space16,
                    end = if (compact) BlinkDimens.Space8 else BlinkDimens.Space16,
                    bottom = if (compact) BlinkDimens.Space8 else BlinkDimens.Space12
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact) BlinkDimens.Space2 else BlinkDimens.Space4)
        ) {
            // 短剧剧名：显示在进度信息上方
            if (isDrama && dramaName.isNotBlank()) {
                Text(
                    text = dramaName,
                    color = Color.White,
                    style = typography.sub.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            Text(
                text = PlayProgressStore.formatTime(displayed) + " / " +
                    PlayProgressStore.formatTime(duration),
                color = Color.White,
                style = typography.caption.copy(
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1
            )
            OsdProgressSlider(
                value = if (dragging) dragValue else progress,
                onDragValue = onDrag,
                onDragFinished = onDragFinished,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 22.dp else 26.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 2.dp)
            ) {
                val btnSize = if (compact) 32.dp else 40.dp
                val glyph = if (compact) 20.dp else 24.dp
                OsdIconButton(
                    iconRes = if (playing) R.drawable.ic_osd_pause else R.drawable.icon_play,
                    desc = if (playing) "暂停" else "播放",
                    onClick = onPlayToggle,
                    buttonSize = btnSize,
                    iconSize = glyph
                )
                OsdIconButton(
                    iconRes = R.drawable.ic_osd_rewind,
                    desc = "快退 10 秒",
                    onClick = onRewind,
                    buttonSize = btnSize,
                    iconSize = glyph
                )
                OsdIconButton(
                    iconRes = R.drawable.ic_osd_forward,
                    desc = "快进 10 秒",
                    onClick = onForward,
                    buttonSize = btnSize,
                    iconSize = glyph
                )
                if (onPrevious != null) {
                    OsdIconButton(
                        iconRes = R.drawable.ic_osd_prev,
                        desc = "上一集",
                        onClick = onPrevious,
                        buttonSize = btnSize,
                        iconSize = glyph
                    )
                }
                if (onNext != null) {
                    OsdIconButton(
                        iconRes = R.drawable.ic_osd_next,
                        desc = "下一集",
                        onClick = onNext,
                        buttonSize = btnSize,
                        iconSize = glyph
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                val introAction = onIntro ?: onIntroOutro
                if (introAction != null) {
                    OsdTextButton(text = "片头", compact = compact, onClick = introAction)
                }
                val outroAction = onOutro
                if (outroAction != null) {
                    OsdTextButton(text = "片尾", compact = compact, onClick = outroAction)
                }
                OsdTextButton(text = "选集", compact = compact, onClick = onEpisodes)
                OsdIconButton(
                    iconRes = R.drawable.icon_rotate,
                    desc = if (previewMode) "全屏播放" else "切换横竖屏",
                    onClick = onRotate,
                    buttonSize = btnSize,
                    iconSize = glyph
                )
            }
        }
    }
}

/** 极简白色进度条：细白线 + 小圆点，支持拖动与点击 */
@Composable
private fun OsdProgressSlider(
    value: Float,
    onDragValue: (Float) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestDrag by rememberUpdatedState(onDragValue)
    val latestFinish by rememberUpdatedState(onDragFinished)
    val clamped = value.coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val w = size.width.coerceAtLeast(1)
                fun emit(x: Float) {
                    latestDrag((x / w).coerceIn(0f, 1f))
                }
                emit(down.position.x)
                drag(down.id) { change ->
                    change.consume()
                    emit(change.position.x)
                }
                latestFinish()
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.35f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White)
        )
        val thumbSize = 10.dp
        Box(
            modifier = Modifier
                .offset(x = (maxWidth - thumbSize) * clamped)
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** 播放器顶栏/底栏纯白图标按钮（无底色） */
@Composable
private fun OsdIconButton(
    iconRes: Int,
    desc: String,
    onClick: () -> Unit,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 24.dp
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = desc,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}

/** 播放器顶栏/底栏纯白文字按钮 */
@Composable
private fun OsdTextButton(
    text: String,
    highlighted: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color.White,
            style = typography.caption.copy(
                fontSize = if (compact) 12.sp else 14.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
            ),
            maxLines = 1
        )
    }
}

/** 播放器右上角状态：当前时间 + 电量 */
@Composable
private fun OsdStatusInfo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val typography = LocalBlinkTypography.current
    var clock by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
    }
    var battery by remember { mutableStateOf(readBatteryLevel(context)) }
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (isActive) {
            clock = fmt.format(Date())
            delay(10_000L)
        }
    }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                parseBatteryLevel(intent)?.let { battery = it }
            }
        }
        try {
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
        }
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = clock,
            color = Color.White.copy(alpha = 0.92f),
            style = typography.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
            maxLines = 1
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BatteryGlyph(level = battery)
            Text(
                text = "$battery%",
                color = Color.White.copy(alpha = 0.92f),
                style = typography.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BatteryGlyph(level: Int, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 22.dp, height = 11.dp)) {
        val stroke = 1.2.dp.toPx()
        val tipW = 2.dp.toPx()
        val bodyW = size.width - tipW
        drawRoundRect(
            color = Color.White.copy(alpha = 0.9f),
            topLeft = Offset.Zero,
            size = Size(bodyW, size.height),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(stroke)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.9f),
            topLeft = Offset(bodyW + 0.5.dp.toPx(), size.height * 0.3f),
            size = Size(tipW, size.height * 0.4f),
            cornerRadius = CornerRadius(1.dp.toPx())
        )
        val pad = 2.2.dp.toPx()
        val maxW = (bodyW - pad * 2).coerceAtLeast(0f)
        val fillW = maxW * (level.coerceIn(0, 100) / 100f)
        if (fillW > 0f) {
            drawRoundRect(
                color = if (level <= 20) Color(0xFFFF4D4F) else Color.White,
                topLeft = Offset(pad, pad),
                size = Size(fillW, (size.height - pad * 2).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
    }
}

private fun parseBatteryLevel(intent: Intent?): Int? {
    if (intent == null) return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    return (level * 100 / scale).coerceIn(0, 100)
}

private fun readBatteryLevel(context: Context): Int {
    return try {
        parseBatteryLevel(
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ) ?: 100
    } catch (_: Throwable) {
        100
    }
}
