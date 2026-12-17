package com.motusplayer.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.CAR_MODE_SCALE
import com.motusplayer.core.model.Chapter
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.Status
import com.motusplayer.core.model.VideoEq
import com.motusplayer.core.player.SleepTimerState
import com.motusplayer.ui.R
import com.motusplayer.ui.common.formatDuration
import com.motusplayer.ui.theme.PlayerColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 现代沉浸全屏播放页：
 * - 真正隐藏系统状态栏/导航栏（Edge-to-Edge 沉浸）
 * - 三段式渐变控制层（顶部标题/选集/音轨/字幕 + 中央主控 + 底部进度条与快捷栏）
 * - 横屏右侧半透明抽屉 / 竖屏圆角底部面板
 * - 手势亮度/音量增益/滑动定位/长按倍速/双指缩放 + 后台音频衔接
 */

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    mediaId: Long?,
    url: String?,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val currentMedia by viewModel.currentMedia.collectAsStateWithLifecycle()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val preparedSubtitles by viewModel.preparedSubtitles.collectAsStateWithLifecycle()
    val subtitleDelay by viewModel.subtitleDelayMs.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val aspectMode by viewModel.aspectMode.collectAsStateWithLifecycle()
    val gain by viewModel.volumeGainPercent.collectAsStateWithLifecycle()

    val playback = session.playback
    val isPlaying = playback.status == Status.PLAYING
    val inPip = activity?.isInPictureInPictureMode == true
    // 车机模式：控制栏常显、手势全关、边缘按钮接管音量/亮度（§UI Scale System）
    val carMode = settings.carModeEnabled
    // 读取 configuration 确保 PiP / 旋转触发重组
    LocalConfiguration.current

    // ── 打开媒体 ────────────────────────────────────────────────
    LaunchedEffect(mediaId, url) {
        when {
            mediaId != null && mediaId > 0 -> viewModel.open(mediaId)
            !url.isNullOrBlank() -> viewModel.openExternalUri(url)
        }
    }

    // ── 局部交互状态 ─────────────────────────────────────────────
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var lockHintVisible by remember { mutableStateOf(false) }
    var panelVisible by remember { mutableStateOf(false) }
    var activePanelTab by remember { mutableStateOf(PlayerPanelTab.SETTINGS) }
    var feedback by remember { mutableStateOf<GestureFeedback?>(null) }
    var seekPreview by remember { mutableLongStateOf(-1L) }
    var sliderScrubbing by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var userOverrodeOrientation by remember { mutableStateOf(false) }

    val savedToast = stringResource(R.string.player_screenshot_saved)
    val failedToast = stringResource(R.string.player_screenshot_failed)
    val subLoadedPattern = stringResource(R.string.panel_subtitle_loaded)
    val subFailedToast = stringResource(R.string.panel_subtitle_load_failed)
    val decoderSwitchedPattern = stringResource(R.string.player_decoder_switched)
    val decoderAutoLabel = stringResource(R.string.panel_decoder_auto)
    val decoderHwLabel = stringResource(R.string.panel_decoder_hw)
    val decoderSwLabel = stringResource(R.string.panel_decoder_sw)

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.addManualSubtitle(uri.toString()) { loadedName ->
                viewModel.showToast(
                    if (loadedName != null) subLoadedPattern.format(loadedName) else subFailedToast
                )
            }
        }
    }

    // ── 系统栏全屏沉浸 + 退出恢复 ───────────────────────────────
    DisposableEffect(view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window?.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // ── 播放常亮 ────────────────────────────────────────────────
    DisposableEffect(isPlaying) {
        val window = activity?.window
        if (isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { }
    }

    // ── 生命周期：切后台自动落盘并交接音频服务 ──────────────────
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppBackgrounded(activity?.isInPictureInPictureMode == true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ── 按视频宽高比自动横竖屏 ──────────────────────────────────
    LaunchedEffect(playback.videoSize, settings.autoRotateByVideoAspect) {
        val size = playback.videoSize ?: return@LaunchedEffect
        if (settings.autoRotateByVideoAspect && !userOverrodeOrientation && !inPip) {
            activity?.requestedOrientation = aspectOrientation(size.first, size.second)
        }
    }

    // ── 控制条 3.5 秒自动隐藏（车机模式常显，不自动隐藏）─────────
    LaunchedEffect(controlsVisible, isPlaying, locked, panelVisible, sliderScrubbing, carMode) {
        if (controlsVisible && isPlaying && !locked && !panelVisible && !sliderScrubbing && !carMode) {
            kotlinx.coroutines.delay(3_500L)
            controlsVisible = false
        }
    }

    // 进入车机模式时强制展开控制栏
    LaunchedEffect(carMode) {
        if (carMode) controlsVisible = true
    }

    // ── 车机模式边缘按钮的步进动作（手势关闭后由此接管）──────────
    val stepVolume: (Int) -> Unit = { direction ->
        audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val step = (max / 15f).coerceAtLeast(1f)
            val next = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + direction * step)
                .coerceIn(0f, max.toFloat())
            am.setStreamVolume(AudioManager.STREAM_MUSIC, next.roundToInt(), 0)
            feedback = GestureFeedback.Volume((next / max * 100).roundToInt())
        }
    }
    val stepBrightness: (Float) -> Unit = { delta ->
        activity?.window?.let { window ->
            val lp = window.attributes
            val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
            val next = (current + delta).coerceIn(0.01f, 1f)
            lp.screenBrightness = next
            window.attributes = lp
            feedback = GestureFeedback.Brightness((next * 100).roundToInt())
        }
    }

    LaunchedEffect(lockHintVisible, locked) {
        if (lockHintVisible && locked) {
            kotlinx.coroutines.delay(2_200L)
            lockHintVisible = false
        }
    }

    LaunchedEffect(feedback) {
        if (feedback != null) {
            kotlinx.coroutines.delay(1_200L)
            feedback = null
        }
    }

    // ── 播放结束处理 ────────────────────────────────────────────
    LaunchedEffect(playback.status) {
        if (playback.status == Status.ENDED) {
            val next = viewModel.onEnded()
            if (next != null && next > 0) onOpenMedia(next)
        }
    }

    BackHandler {
        when {
            panelVisible -> panelVisible = false
            locked -> lockHintVisible = true
            else -> {
                viewModel.saveNow()
                onBack()
            }
        }
    }

    val density = LocalDensity.current
    val thresholdPx = with(density) { settings.gestureThresholdDp.dp.toPx() }

    val gestureModifier = Modifier.playerGestures(
        enabled = !locked && !panelVisible && !inPip && !carMode,
        locked = locked,
        thresholdPx = thresholdPx
    ) { event ->
        when (event) {            GestureEvent.SingleTap -> {
                controlsVisible = !controlsVisible
            }

            is GestureEvent.DoubleTap -> {
                when (event.zone) {
                    GestureZone.LEFT ->
                        if (settings.seekGestureEnabled) viewModel.seekRelative(-settings.doubleTapSeekMs)
                    GestureZone.RIGHT ->
                        if (settings.seekGestureEnabled) viewModel.seekRelative(settings.doubleTapSeekMs)
                    GestureZone.CENTER -> viewModel.togglePlayPause()
                }
            }

            is GestureEvent.VerticalDrag -> {
                if (event.zone == GestureZone.LEFT) {
                    if (!settings.brightnessGestureEnabled) return@playerGestures
                    val window = activity?.window ?: return@playerGestures
                    val lp = window.attributes
                    val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                    val next = (current + event.deltaFraction * 1.6f).coerceIn(0.01f, 1f)
                    lp.screenBrightness = next
                    window.attributes = lp
                    feedback = GestureFeedback.Brightness((next * 100).roundToInt())
                } else {
                    if (!settings.volumeGestureEnabled) return@playerGestures
                    val am = audioManager ?: return@playerGestures
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val raw = current + event.deltaFraction * max * 1.6f

                    val currentGain = viewModel.volumeGainPercent.value
                    if (raw >= max) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
                        val nextGain = (currentGain + (event.deltaFraction * 120).roundToInt()).coerceIn(100, 200)
                        viewModel.setVolumeGain(nextGain)
                        feedback = GestureFeedback.Gain(nextGain)
                    } else {
                        val next = raw.coerceIn(0f, max.toFloat())
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, next.roundToInt(), 0)
                        if (currentGain > 100 && next < max - 0.5f) {
                            viewModel.setVolumeGain(100)
                        }
                        feedback = GestureFeedback.Volume((next / max * 100).roundToInt())
                    }
                }
            }

            is GestureEvent.HorizontalDrag -> {
                if (!settings.seekGestureEnabled) return@playerGestures
                val duration = playback.durationMs
                if (duration > 0) {
                    // 位置走高频 Flow（session.playback.positionMs 已不含进度）
                    val basePos = viewModel.positionState.value.positionMs
                    val delta = (event.deltaFraction * settings.horizontalSeekSpanMs).toLong()
                    seekPreview = (basePos + delta).coerceIn(0L, duration)
                    feedback = GestureFeedback.Seek(seekPreview, delta)
                }
            }

            GestureEvent.HorizontalEnd -> {
                val target = seekPreview
                if (target >= 0) {
                    val basePos = viewModel.positionState.value.positionMs
                    if (abs(target - basePos) > 1_000L) {
                        viewModel.seekTo(target)
                    }
                    seekPreview = -1L
                    feedback = null
                }
            }

            is GestureEvent.LongPress -> {
                if (event.pressed) {
                    viewModel.setTemporarySpeed(settings.longPressSpeed)
                    feedback = GestureFeedback.Speed(settings.longPressSpeed)
                } else {
                    viewModel.restoreNormalSpeed()
                    feedback = null
                }
            }

            is GestureEvent.Pinch -> {
                zoom = (zoom * event.scale).coerceIn(1f, 5f)
                pan += event.pan
            }
        }
    }

    val currentIdx = remember(playlist, currentMedia) {
        val id = currentMedia?.id ?: -1L
        playlist.indexOfFirst { it.id == id }
    }
    val hasPrev = currentIdx > 0
    val hasNext = currentIdx >= 0 && currentIdx + 1 < playlist.size

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscape = maxWidth > maxHeight

        // ── 控件缩放（§UI Scale System）─────────────────────────────
        // 只作用于控制层，不影响视频画面尺寸。缩放后可用宽度会等比缩小，
        // 因此：① 缩放不得把可用宽度压到 MIN_CONTROL_WIDTH_DP 以下；
        //       ② 折叠判定（compact）按缩放后的等效宽度算，否则 1.6× 必然溢出。
        val requestedScale = if (carMode) CAR_MODE_SCALE else settings.uiScaleFactor
        val fitScale = (maxWidth.value / MIN_CONTROL_WIDTH_DP).coerceAtLeast(1f)
        val overlayScale = requestedScale.coerceAtMost(fitScale)
        val overlayDensity = remember(density, overlayScale) {
            if (overlayScale == 1f) density
            else Density(density.density * overlayScale, density.fontScale)
        }
        val compact = (maxWidth / overlayScale) < 600.dp

        // ── 视频渲染层 ─────────────────────────────────────────────
        val containerRatio = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val videoRatio = playback.videoSize
            ?.takeIf { it.second > 0 }
            ?.let { it.first.toFloat() / it.second }
            ?: (16f / 9f)

        val targetRatio = when (aspectMode) {
            AspectMode.RATIO_16_9 -> 16f / 9f
            AspectMode.RATIO_4_3 -> 4f / 3f
            else -> videoRatio
        }

        val surfaceModifier = when (aspectMode) {
            AspectMode.STRETCH -> Modifier.fillMaxSize()
            AspectMode.FILL -> if (targetRatio > containerRatio) {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxWidth().aspectRatio(targetRatio)
            }
            else -> if (targetRatio > containerRatio) {
                Modifier.fillMaxWidth().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            }
        }

        val renderModifier = if (session.engineKind == EngineKind.MPV) {
            Modifier.fillMaxSize()
        } else {
            surfaceModifier
        }

        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).also { viewModel.attachSurface(it) }
            },
            modifier = renderModifier
                .align(Alignment.Center)
                .graphicsLayer(
                    scaleX = zoom,
                    scaleY = zoom,
                    translationX = pan.x,
                    translationY = pan.y
                )
        )

        // ── 手势交互层 ─────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier)
                .pinchZoom(enabled = !locked && !panelVisible && !inPip) { scaleDelta, panDelta ->
                    zoom = (zoom * scaleDelta).coerceIn(1f, 5f)
                    pan += panDelta
                }
                .then(
                    if (locked) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { lockHintVisible = !lockHintVisible }
                    } else Modifier
                )
        )

        // ── 字幕层 ─────────────────────────────────────────────────
        SubtitleText(
            text = session.subtitleText,
            fontSizeSp = if (inPip) 11f else settings.subtitleFontSizeSp,
            outlineDp = settings.subtitleOutlineWidthDp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    horizontal = 24.dp,
                    vertical = when {
                        inPip -> 8.dp
                        controlsVisible && !locked -> if (isLandscape) 112.dp else 132.dp
                        else -> settings.subtitleBottomMarginDp.dp
                    }
                )
        )

        if (!inPip) {
            // ── 手势 HUD 浮层 ──────────────────────────────────────
            feedback?.let {
                GestureFeedbackHud(
                    feedback = it,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 68.dp)
                )
            }

            // ── 缓冲指示器 ─────────────────────────────────────────
            if (playback.status == Status.BUFFERING || playback.status == Status.PREPARING) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(44.dp),
                    color = PlayerColors.accent,
                    strokeWidth = 3.dp
                )
            }

            // ── 非致命状态提示自动转成顶部 Toast ────────────────────
            LaunchedEffect(session.message, session.errorKind) {
                val msg = session.message
                if (msg != null && session.errorKind == null) {
                    viewModel.showToast(msg)
                    viewModel.consumeMessage()
                }
            }

            // ── 顶部 + 中央 + 底部三段式沉浸控制层 ───────────────────
            AnimatedVisibility(
                visible = controlsVisible && !locked && !panelVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                ScaledControlLayer(overlayScale) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TopPlayerBar(
                            title = title,
                            engineKind = session.engineKind,
                            decoderMode = session.decoderMode,
                            isLandscape = isLandscape,
                            hasEpisodes = playlist.size > 1 || session.tracks.chapters.isNotEmpty(),
                            hdr = playback.hdr,
                            showHdrBadge = settings.showHdrBadge,
                            onBack = { viewModel.saveNow(); onBack() },
                            onOpenEpisodes = {
                                activePanelTab = PlayerPanelTab.EPISODES
                                panelVisible = true
                            },
                            onOpenAudio = {
                                activePanelTab = PlayerPanelTab.AUDIO
                                panelVisible = true
                            },
                            onOpenSubtitle = {
                                activePanelTab = PlayerPanelTab.SUBTITLE
                                panelVisible = true
                            },
                            onOpenSettings = {
                                activePanelTab = PlayerPanelTab.SETTINGS
                                panelVisible = true
                            },
                            modifier = Modifier.align(Alignment.TopCenter)
                        )

                        if (session.errorKind == null) {
                            CenterPlaybackControls(
                                isPlaying = isPlaying,
                                hasPrev = hasPrev,
                                hasNext = hasNext,
                                seekStepSec = (settings.doubleTapSeekMs / 1000L).toInt(),
                                onPrev = { viewModel.playPrevious() },
                                onRewind = { viewModel.seekRelative(-settings.doubleTapSeekMs) },
                                onPlayPause = { viewModel.togglePlayPause() },
                                onForward = { viewModel.seekRelative(settings.doubleTapSeekMs) },
                                onNext = { viewModel.playNext() },
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }

                        BottomPlayerBar(
                            compact = compact,
                            viewModel = viewModel,
                            seekPreview = seekPreview,
                            durationMs = playback.durationMs,
                            speed = playback.speed,
                            aspectMode = aspectMode,
                            decoderMode = session.decoderMode,
                            chapters = session.tracks.chapters,
                            sleepTimer = sleepTimer,
                            onSeekScrub = { target ->
                                sliderScrubbing = true
                                seekPreview = target
                            },
                            onSeekCommit = { target ->
                                sliderScrubbing = false
                                seekPreview = -1L
                                viewModel.seekTo(target)
                            },
                            onLock = {
                                locked = true
                                controlsVisible = false
                                lockHintVisible = true
                            },
                            onOpenSpeed = {
                                activePanelTab = PlayerPanelTab.SETTINGS
                                panelVisible = true
                            },
                            onCycleAspect = {
                                val entries = AspectMode.entries
                                val next = entries[(entries.indexOf(aspectMode) + 1) % entries.size]
                                viewModel.setAspectMode(next)
                            },
                            onToggleHwSw = {
                                val next = viewModel.toggleQuickHwSw()
                                val label = if (next == DecoderMode.SW) decoderSwLabel else decoderHwLabel
                                viewModel.showToast(decoderSwitchedPattern.format(label))
                            },
                            onOpenSleep = {
                                activePanelTab = PlayerPanelTab.SETTINGS
                                panelVisible = true
                            },
                            onScreenshot = { viewModel.captureScreenshot(savedToast, failedToast) },
                            onPip = {
                                activity?.let { act ->
                                    val w = playback.videoSize?.first ?: 16
                                    val h = playback.videoSize?.second ?: 9
                                    enterPip(act, w, h)
                                }
                            },
                            onRotate = {
                                userOverrodeOrientation = true
                                activity?.requestedOrientation = if (isLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }

            // ── 车机模式边缘按钮（常驻，不随控制栏显隐）───────────────
            if (carMode && !locked) {
                CarModeEdgeControls(
                    onVolumeUp = { stepVolume(1) },
                    onVolumeDown = { stepVolume(-1) },
                    onBrightnessUp = { stepBrightness(0.1f) },
                    onBrightnessDown = { stepBrightness(-0.1f) }
                )
            }

            // ── 错误弹窗（置顶居中，不与中央控制按钮重叠）────────────
            if (session.errorKind != null && session.message != null) {
                ErrorBanner(
                    message = session.message!!,
                    showRetrySystem = session.engineKind != EngineKind.SYSTEM,
                    onRetrySoftware = {
                        viewModel.setDecoderMode(DecoderMode.SW)
                        viewModel.consumeMessage()
                    },
                    onRetrySystem = {
                        viewModel.retryWithSystemEngine()
                        viewModel.consumeMessage()
                    },
                    onDismiss = { viewModel.consumeMessage() },
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // ── 锁定态解锁浮标 ─────────────────────────────────────
            AnimatedVisibility(
                visible = locked && lockHintVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
            ) {
                LockUnlockPill(onUnlock = {
                    locked = false
                    lockHintVisible = false
                    controlsVisible = true
                })
            }

            // ── Toast ──────────────────────────────────────────────
            toast?.let { text ->
                Surface(
                    color = PlayerColors.glassSurface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 64.dp)
                ) {
                    Text(
                        text = text,
                        color = PlayerColors.text,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                LaunchedEffect(text) {
                    kotlinx.coroutines.delay(2_200L)
                    viewModel.consumeToast()
                }
            }

            // ── 自适应右侧抽屉 / 底部面板 ─────────────────────────
            ScaledControlLayer(overlayScale) {
                AdaptivePlayerPanel(
                    visible = panelVisible,
                    isLandscape = isLandscape,
                    activeTab = activePanelTab,
                    onSelectTab = { activePanelTab = it },
                    engineKind = session.engineKind,
                    tracks = session.tracks,
                    speed = playback.speed,
                    aspect = aspectMode,
                    decoder = session.decoderMode,
                    activeDecoderName = playback.activeDecoderName,
                    videoEq = session.videoEq,
                    deband = session.deband,
                    interpolation = session.interpolation,
                    audioDelayMs = session.audioDelayMs,
                    backgroundAudio = settings.backgroundAudio,
                    sleepTimer = sleepTimer,
                    subtitleDelayMs = subtitleDelay,
                    subtitleFontSizeSp = settings.subtitleFontSizeSp,
                    subtitleBottomMarginDp = settings.subtitleBottomMarginDp,
                    subtitleEncoding = settings.subtitleEncodingOverride,
                    externalSubtitles = preparedSubtitles,
                    playlist = playlist,
                    currentMediaId = currentMedia?.id,
                    volumeGainPercent = gain,
                    onSelectEngine = { viewModel.switchEngine(it) },
                    onSpeed = { viewModel.setSpeed(it) },
                    onAspect = { viewModel.setAspectMode(it) },
                    onDecoder = { mode ->
                        viewModel.setDecoderMode(mode)
                        val label = when (mode) {
                            DecoderMode.AUTO -> decoderAutoLabel
                            DecoderMode.HW -> decoderHwLabel
                            DecoderMode.SW -> decoderSwLabel
                        }
                        viewModel.showToast(decoderSwitchedPattern.format(label))
                    },
                    onVideoEq = { viewModel.setVideoEq(it) },
                    onDeband = { viewModel.setDeband(it) },
                    onInterpolation = { viewModel.setInterpolation(it) },
                    onAudioDelay = { viewModel.setAudioDelay(it) },
                    onBackgroundAudio = { viewModel.setBackgroundAudio(it) },
                    onSleepTimer = { viewModel.setSleepTimer(it) },
                    onAudio = { viewModel.selectAudio(it) },
                    onVolumeGain = { viewModel.setVolumeGain(it) },
                    onSubtitle = { viewModel.selectSubtitle(it) },
                    onLoadExternalSubtitle = { subtitlePicker.launch(arrayOf("*/*")) },
                    onSubtitleDelay = { viewModel.setSubtitleDelay(it) },
                    onSubtitleFontSize = { viewModel.setSubtitleFontSize(it) },
                    onSubtitleBottomMargin = { viewModel.setSubtitleBottomMargin(it) },
                    onSubtitleEncoding = { viewModel.setSubtitleEncoding(it) },
                    onSelectEpisode = { id ->
                        panelVisible = false
                        viewModel.playEpisode(id)
                    },
                    onSelectChapter = { idx ->
                        panelVisible = false
                        viewModel.seekToChapter(idx)
                    },
                    onDismiss = { panelVisible = false }
                )
            }
        }
    }
}

/**
 * 按 [scale] 缩放子树内的所有 dp / sp（§UI Scale System / Coding Rule #1）。
 *
 * 通过覆写 [LocalDensity] 实现，而非逐个控件乘系数：
 * 控制层内所有既有尺寸（图标、间距、字号）自动等比放大，新增控件无需额外处理。
 * 只包裹控制层，不包裹视频画面——画面尺寸由比例模式与 Surface 决定，不应随 UI 缩放。
 */
@Composable
private fun ScaledControlLayer(scale: Float, content: @Composable () -> Unit) {
    if (scale == 1f) {
        content()
        return
    }
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(base.density * scale, base.fontScale),
        content = content
    )
}

// ═══════════════════════════════════════════════════════════════════════════
// 顶部 / 中央 / 底部控制栏组件
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun TopPlayerBar(
    title: String,
    engineKind: EngineKind,
    decoderMode: DecoderMode,
    isLandscape: Boolean,
    hasEpisodes: Boolean,
    hdr: com.motusplayer.core.model.HdrKind,
    showHdrBadge: Boolean,
    onBack: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSubtitle: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engineTag = when (engineKind) {
        EngineKind.MPV -> stringResource(R.string.player_engine_mpv)
        EngineKind.MEDIA3 -> stringResource(R.string.player_engine_media3)
        EngineKind.SYSTEM -> stringResource(R.string.player_engine_system)
    }
    val modeTag = when (decoderMode) {
        DecoderMode.SW -> stringResource(R.string.player_sw_short)
        DecoderMode.HW, DecoderMode.AUTO -> stringResource(R.string.player_hw_short)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(PlayerColors.scrimTop, Color.Transparent)))
            .safeDrawingPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.player_back),
                tint = Color.White
            )
        }

        // 标题组：标题 + 技术元信息（引擎 · 解码 · HDR）。
        // 元信息降级为中性灰、无描边，避免抢走标题的视觉权重。
        Column(modifier = Modifier.weight(1f).padding(start = 2.dp, end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            MetaRow(
                engineTag = engineTag,
                modeTag = modeTag,
                hdr = hdr,
                showHdrBadge = showHdrBadge,
                isLandscape = isLandscape
            )
        }

        // 操作组：收进一枚玻璃胶囊，与标题组分隔出清晰的视觉边界。
        GlassActionCluster {
            if (hasEpisodes) {
                ClusterIcon(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = stringResource(R.string.player_episodes),
                    onClick = onOpenEpisodes
                )
            }
            ClusterIcon(
                icon = Icons.Rounded.Audiotrack,
                contentDescription = stringResource(R.string.player_audio),
                onClick = onOpenAudio
            )
            ClusterIcon(
                icon = Icons.Rounded.Subtitles,
                contentDescription = stringResource(R.string.player_subtitle),
                onClick = onOpenSubtitle
            )
            ClusterIcon(
                icon = Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.player_more),
                onClick = onOpenSettings
            )
        }
    }
}

/**
 * 顶部元信息行：`引擎 · 解码` 后可选 HDR 徽标，末尾在横屏时追加系统时钟。
 *
 * 原实现把引擎/解码做成带描边的强调色 chip，视觉权重高于标题；
 * 这里统一降为中性灰小字，HDR 作为唯一保留色彩的高信息量标记。
 */
@Composable
private fun MetaRow(
    engineTag: String,
    modeTag: String,
    hdr: com.motusplayer.core.model.HdrKind,
    showHdrBadge: Boolean,
    isLandscape: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$engineTag · $modeTag",
            style = MaterialTheme.typography.labelSmall,
            color = PlayerColors.textSecondary.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (showHdrBadge && hdr != com.motusplayer.core.model.HdrKind.NONE) {
            HdrBadge()
        }
        if (isLandscape) {
            SystemClockBatteryPill()
        }
    }
}

/** HDR 徽标：仅此处保留金色，因它是画面能力的关键标识。 */
@Composable
private fun HdrBadge() {
    Surface(
        color = PlayerColors.gold.copy(alpha = 0.18f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(0.75.dp, PlayerColors.gold.copy(alpha = 0.45f))
    ) {
        Text(
            text = stringResource(R.string.player_hdr),
            style = MaterialTheme.typography.labelSmall,
            color = PlayerColors.gold,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp)
        )
    }
}

/** 玻璃胶囊容器：把并排的图标按钮归为一组，降低顶栏的视觉碎片感。 */
@Composable
private fun GlassActionCluster(content: @Composable RowScope.() -> Unit) {
    Surface(
        color = PlayerColors.glassChip,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, PlayerColors.glassBorder)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.padding(horizontal = 2.dp),
            content = content
        )
    }
}

/** 胶囊内的图标按钮：比标准 IconButton 略紧凑，48dp 触达区仍达标。 */
@Composable
private fun ClusterIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun SystemClockBatteryPill() {
    val context = LocalContext.current
    var timeText by remember { mutableStateOf(currentClock()) }
    var batteryPct by remember { mutableIntStateOf(currentBattery(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            timeText = currentClock()
            batteryPct = currentBattery(context)
            kotlinx.coroutines.delay(30_000L)
        }
    }

    Surface(
        color = Color.Black.copy(alpha = 0.4f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = if (batteryPct > 0) "$timeText · $batteryPct%" else timeText,
            style = MaterialTheme.typography.labelSmall,
            color = PlayerColors.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CenterPlaybackControls(
    isPlaying: Boolean,
    hasPrev: Boolean,
    hasNext: Boolean,
    seekStepSec: Int,
    onPrev: () -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onForward: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (hasPrev) {
            FrostedCircleButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.player_prev_episode),
                size = 40.dp,
                iconSize = 22.dp,
                onClick = onPrev
            )
        }
        // 步长图标与文案跟随设置值，而非固定 10 秒
        SeekStepButton(
            forward = false,
            stepSec = seekStepSec,
            size = 48.dp,
            onClick = onRewind
        )
        FrostedCircleButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
            size = 68.dp,
            iconSize = 38.dp,
            onClick = onPlayPause,
            emphasized = true
        )
        SeekStepButton(
            forward = true,
            stepSec = seekStepSec,
            size = 48.dp,
            onClick = onForward
        )
        if (hasNext) {
            FrostedCircleButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next_episode),
                size = 40.dp,
                iconSize = 22.dp,
                onClick = onNext
            )
        }
    }
}

/**
 * 快退/快进按钮：图标内叠加步长秒数，与用户配置的 [com.motusplayer.core.model.GlobalSettings.doubleTapSeekMs] 保持一致。
 *
 * 原实现写死 `Replay10` / `Forward10` 图标，实际动作却执行配置值，
 * 用户把步长改成 30 秒后按钮仍显示 10，属于误导性反馈。
 */
@Composable
private fun SeekStepButton(
    forward: Boolean,
    stepSec: Int,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val label = if (forward) {
        stringResource(R.string.player_seek_forward, stepSec)
    } else {
        stringResource(R.string.player_seek_back, stepSec)
    }
    Surface(
        shape = CircleShape,
        color = Color(0x8A0A0D14),
        contentColor = Color.White,
        border = BorderStroke(1.dp, PlayerColors.glassBorder),
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                contentDescription = label,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = "$stepSec",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun FrostedCircleButton(
    icon: ImageVector,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (emphasized) PlayerColors.accent.copy(alpha = 0.92f) else Color(0x8A0A0D14),
        contentColor = if (emphasized) Color(0xFF062621) else Color.White,
        border = BorderStroke(1.dp, if (emphasized) Color.Transparent else PlayerColors.glassBorder),
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * 进度行：唯一订阅高频 [com.motusplayer.core.player.PositionTick] 的节点。
 *
 * 播放位置（MPV ~1Hz / Media3 4Hz）只驱动本 composable 重组，
 * 既不牵动整个 [PlayerScreen]，也不牵动同级的操作按钮行。
 */
@Composable
private fun PlayerProgressRow(
    viewModel: PlayerViewModel,
    seekPreview: Long,
    durationMs: Long,
    chapters: List<Chapter>,
    onSeekScrub: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit
) {
    val tick by viewModel.positionState.collectAsStateWithLifecycle()
    val positionMs = if (seekPreview >= 0) seekPreview else tick.positionMs
    val bufferedMs = tick.bufferedMs
    val scrubbing = seekPreview >= 0

    val tabularStyle = MaterialTheme.typography.labelMedium.copy(
        fontFeatureSettings = "tnum"
    )
    var lastScrubTarget by remember { mutableLongStateOf(-1L) }

    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // 气泡槽位固定高度，拖动时布局不跳动；宽度按轨道宽度换算以便跟随拇指
        val labelWidth = 54.dp
        val trackWidth = (maxWidth - labelWidth * 2).coerceAtLeast(1.dp)
        val bubbleWidth = 64.dp
        val bubbleX = (trackWidth * fraction + labelWidth - bubbleWidth / 2)
            .coerceIn(0.dp, maxWidth - bubbleWidth)

        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            ) {
                if (scrubbing && durationMs > 0) {
                    ScrubBubble(
                        text = formatDuration(positionMs),
                        modifier = Modifier.offset(x = bubbleX)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDuration(positionMs),
                    style = tabularStyle,
                    color = if (scrubbing) PlayerColors.accent else PlayerColors.text,
                    fontWeight = if (scrubbing) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.width(labelWidth),
                    textAlign = TextAlign.Start
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Slider(
                        value = fraction,
                        onValueChange = { frac ->
                            if (durationMs > 0) {
                                val target = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                                lastScrubTarget = target
                                onSeekScrub(target)
                            }
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0) {
                                val commitTarget = if (lastScrubTarget >= 0L) lastScrubTarget else positionMs
                                lastScrubTarget = -1L
                                onSeekCommit(commitTarget)
                            } else {
                                lastScrubTarget = -1L
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerColors.accent,
                            activeTrackColor = PlayerColors.accent,
                            inactiveTrackColor = if (bufferedMs > positionMs && durationMs > 0) {
                                Color.White.copy(alpha = 0.36f)
                            } else {
                                Color.White.copy(alpha = 0.24f)
                            }
                        )
                    )
                    if (durationMs > 0 && chapters.isNotEmpty()) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp)
                        ) {
                            val chapterTrackWidth = maxWidth
                            chapters.forEach { ch ->
                                val chFrac = (ch.startMs.toFloat() / durationMs).coerceIn(0f, 1f)
                                if (chFrac > 0.01f && chFrac < 0.99f) {
                                    Box(
                                        modifier = Modifier
                                            .padding(start = chapterTrackWidth * chFrac)
                                            .width(2.dp)
                                            .height(8.dp)
                                            .background(PlayerColors.gold.copy(alpha = 0.85f), CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = formatDuration(durationMs),
                    style = tabularStyle,
                    color = PlayerColors.textSecondary,
                    modifier = Modifier.width(labelWidth),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

/** 拖动进度时的浮标：显示目标时间点，替代原先「只有左侧标签变化」的弱反馈。 */
@Composable
private fun ScrubBubble(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = PlayerColors.accent,
        contentColor = Color(0xFF062621),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.width(64.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(vertical = 2.dp)
        )
    }
}

@Composable
private fun BottomPlayerBar(
    compact: Boolean,
    viewModel: PlayerViewModel,
    seekPreview: Long,
    durationMs: Long,
    speed: Float,
    aspectMode: AspectMode,
    decoderMode: DecoderMode,
    chapters: List<Chapter>,
    sleepTimer: SleepTimerState,
    onSeekScrub: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onLock: () -> Unit,
    onOpenSpeed: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleHwSw: () -> Unit,
    onOpenSleep: () -> Unit,
    onScreenshot: () -> Unit,
    onPip: () -> Unit,
    onRotate: () -> Unit,
    modifier: Modifier = Modifier
) {
    var moreExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, PlayerColors.scrimBottom)))
            .safeDrawingPadding()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
    ) {
        PlayerProgressRow(
            viewModel = viewModel,
            seekPreview = seekPreview,
            durationMs = durationMs,
            chapters = chapters,
            onSeekScrub = onSeekScrub,
            onSeekCommit = onSeekCommit
        )

        Spacer(Modifier.height(2.dp))

        // 动作行分两组：[左侧] 状态与播放调节（倍速/比例/解码），
        // [右侧] 一次性工具（睡眠/截图/画中画/旋转）。
        // 原实现把这些混排在同一行且都用等重图标，用户无法形成操作地图。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToolIcon(
                    icon = Icons.Rounded.LockOpen,
                    contentDescription = stringResource(R.string.player_lock),
                    onClick = onLock
                )

                // 调节类：用 pill 明示「当前值可点开更改」
                ActionPill(text = "${speed}x", onClick = onOpenSpeed)
                ActionPill(text = stringResource(aspectMode.labelRes()), onClick = onCycleAspect)
                ActionPill(
                    text = stringResource(
                        if (decoderMode == DecoderMode.SW) R.string.player_sw_short else R.string.player_hw_short
                    ),
                    onClick = onToggleHwSw
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (compact) {
                    // 窄屏：工具收进溢出菜单，仅保留旋转这类高频项
                    ToolIcon(
                        icon = Icons.Rounded.ScreenRotation,
                        contentDescription = stringResource(R.string.player_rotate),
                        onClick = onRotate
                    )
                    Box {
                        ToolIcon(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.player_more),
                            onClick = { moreExpanded = true }
                        )
                        DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
                                text = { Text(stringResource(R.string.player_sleep_timer)) },
                                onClick = { moreExpanded = false; onOpenSleep() }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                text = { Text(stringResource(R.string.player_screenshot)) },
                                onClick = { moreExpanded = false; onScreenshot() }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null) },
                                text = { Text(stringResource(R.string.player_pip)) },
                                onClick = { moreExpanded = false; onPip() }
                            )
                        }
                    }
                } else {
                    // 宽屏：工具直接铺开，睡眠定时激活时用高亮 pill 显示剩余时间
                    if (sleepTimer.isActive) {
                        ActionPill(
                            text = if (sleepTimer.remainingMs > 0) formatDuration(sleepTimer.remainingMs) else "☾",
                            highlighted = true,
                            onClick = onOpenSleep
                        )
                    } else {
                        ToolIcon(
                            icon = Icons.Rounded.Bedtime,
                            contentDescription = stringResource(R.string.player_sleep_timer),
                            onClick = onOpenSleep
                        )
                    }
                    ToolIcon(
                        icon = Icons.Rounded.CameraAlt,
                        contentDescription = stringResource(R.string.player_screenshot),
                        onClick = onScreenshot
                    )
                    ToolIcon(
                        icon = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.player_pip),
                        onClick = onPip
                    )
                    ToolIcon(
                        icon = Icons.Rounded.ScreenRotation,
                        contentDescription = stringResource(R.string.player_rotate),
                        onClick = onRotate
                    )
                }
            }
        }
    }
}

/** 工具图标：48dp 触达区，视觉上比 pill 更轻，明确区分「开关型」与「调节型」操作。 */
@Composable
private fun ToolIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun ActionPill(
    text: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) PlayerColors.accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f),
        contentColor = if (highlighted) PlayerColors.accent else Color.White,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 手势 HUD / 字幕 / 错误 / 解锁
// ═══════════════════════════════════════════════════════════════════════════

private sealed interface GestureFeedback {
    data class Brightness(val percent: Int) : GestureFeedback
    data class Volume(val percent: Int) : GestureFeedback
    data class Gain(val percent: Int) : GestureFeedback
    data class Seek(val targetMs: Long, val deltaMs: Long) : GestureFeedback
    data class Speed(val speed: Float) : GestureFeedback
}

@Composable
private fun GestureFeedbackHud(feedback: GestureFeedback, modifier: Modifier = Modifier) {
    Surface(
        color = PlayerColors.glassSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (feedback) {
                is GestureFeedback.Brightness -> {
                    Icon(Icons.Rounded.BrightnessHigh, contentDescription = null, tint = PlayerColors.accent)
                    Column {
                        Text(
                            text = stringResource(R.string.gesture_brightness, feedback.percent),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (feedback.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.width(120.dp).height(4.dp),
                            color = PlayerColors.accent,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
                is GestureFeedback.Volume -> {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = PlayerColors.accent)
                    Column {
                        Text(
                            text = stringResource(R.string.gesture_volume, feedback.percent),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (feedback.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.width(120.dp).height(4.dp),
                            color = PlayerColors.accent,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
                is GestureFeedback.Gain -> {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color(0xFFFBBF24))
                    Text(
                        text = stringResource(R.string.gesture_gain, feedback.percent),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                is GestureFeedback.Seek -> {
                    Icon(
                        imageVector = if (feedback.deltaMs >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                        contentDescription = null,
                        tint = PlayerColors.accent
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formatDuration(feedback.targetMs),
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = if (feedback.deltaMs >= 0) {
                                stringResource(R.string.gesture_seek_forward, (feedback.deltaMs / 1000).toInt())
                            } else {
                                stringResource(R.string.gesture_seek_backward, (feedback.deltaMs / 1000).toInt())
                            },
                            color = PlayerColors.textSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                is GestureFeedback.Speed -> {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = PlayerColors.accent)
                    Text(
                        text = stringResource(R.string.gesture_speed, feedback.speed),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleText(
    text: String?,
    fontSizeSp: Float,
    outlineDp: Float,
    modifier: Modifier = Modifier
) {
    if (text.isNullOrBlank()) return
    Box(modifier = modifier, contentAlignment = Alignment.BottomCenter) {
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.Black,
                    offset = Offset(outlineDp, outlineDp),
                    blurRadius = outlineDp * 2.5f
                )
            )
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    showRetrySystem: Boolean,
    onRetrySoftware: () -> Unit,
    onRetrySystem: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = PlayerColors.glassSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = message, color = PlayerColors.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetrySoftware) {
                    Text(stringResource(R.string.player_retry_software), color = PlayerColors.accent)
                }
                if (showRetrySystem) {
                    TextButton(onClick = onRetrySystem) {
                        Text(stringResource(R.string.player_retry_system), color = PlayerColors.accent)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_ok), color = PlayerColors.textSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LockUnlockPill(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = PlayerColors.glassSurface,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .combinedClickable(onClick = {}, onLongClick = onUnlock)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = stringResource(R.string.player_unlock_hint),
                tint = PlayerColors.lockActive,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.player_unlock_hint),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 辅助
// ═══════════════════════════════════════════════════════════════════════════

private fun currentClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun currentBattery(context: Context): Int =
    runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    }.getOrDefault(-1)

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun enterPip(activity: Activity, width: Int, height: Int) {
    if (width <= 0 || height <= 0) return
    val ratio = width.toFloat() / height.toFloat()
    val rational = when {
        ratio > 2.39f -> android.util.Rational(239, 100)
        ratio < 1f / 2.39f -> android.util.Rational(100, 239)
        else -> android.util.Rational(width, height)
    }
    runCatching {
        activity.enterPictureInPictureMode(
            android.app.PictureInPictureParams.Builder()
                .setAspectRatio(rational)
                .build()
        )
    }
}

fun aspectOrientation(width: Int, height: Int): Int =
    if (width > height) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT

/**
 * 控制层在 1.0× 下需要的**最小可用宽度**。
 * 缩放后的等效宽度低于此值时不再放大，避免按钮被裁切（比"按分辨率写死"更稳健）。
 */
private const val MIN_CONTROL_WIDTH_DP = 360f
