package com.motusplayer.engine.mpv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.core.content.ContextCompat
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.Chapter
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineErrorKind
import com.motusplayer.core.model.EngineEvent
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.ExternalSubtitleSpec
import com.motusplayer.core.model.HdrKind
import com.motusplayer.core.model.ImageData
import com.motusplayer.core.model.MediaSpec
import com.motusplayer.core.model.PlaybackState
import com.motusplayer.core.model.PlayerEngine
import com.motusplayer.core.model.SeekMode
import com.motusplayer.core.model.Status
import com.motusplayer.core.model.SubStyle
import com.motusplayer.core.model.TrackEntry
import com.motusplayer.core.model.TrackInfo
import com.motusplayer.core.model.TrackKey
import com.motusplayer.core.model.TrackType
import com.motusplayer.core.model.VideoEq
import com.motusplayer.core.model.VideoSurface
import com.motusplayer.core.model.VideoTransform
import com.motusplayer.core.model.clampSpeed
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * 基于 `mpv-android` 架构的原生 [PlayerEngine] 实现（[EngineKind.MPV]）。
 *
 * 对照 `mpv-android-master`（`BaseMPVView` / `MPVView` / `MPVActivity`）落地：
 * - 完整 `FFmpeg + libass + MediaCodec` 管线，原生支持几乎全部容器、手机录屏/相机 MP4 与特效 ASS；
 * - 实时无缝切换 `mediacodec-copy`（硬解）与 `no`（FFmpeg 软解），无需重建视频管线；
 * - 所有非 Surface 绑定命令与属性查询均派发至专用单线程执行器，避免阻塞 Android 主线程；
 * - 支持原生 `sub-delay` / `audio-delay`、去色带 `deband`、运动插帧 `interpolation`、色彩 EQ、章节列表与 200% 音频增益。
 */
class MpvEngine(
    context: Context,
    initialDecoderMode: DecoderMode = DecoderMode.AUTO,
    initialGpuNext: Boolean = false,
    initialDeband: Boolean = false,
    initialInterpolation: Boolean = false
) : PlayerEngine, MPV.EventObserver {

    override val kind: EngineKind = EngineKind.MPV

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mpvExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "motus-mpv-cmd").apply { isDaemon = true }
    }
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val mpv = MPV()
    @Volatile private var initialized = false
    @Volatile private var released = false
    @Volatile private var eofReached = false
    @Volatile private var pausedFlag = false
    @Volatile private var playbackActive = false
    private val hardwareHwdecSupported: Boolean = MpvOptions.isHardwareMediaCodecReliable(
        hardware = Build.HARDWARE.orEmpty(),
        device = Build.DEVICE.orEmpty(),
        product = Build.PRODUCT.orEmpty(),
        fingerprint = Build.FINGERPRINT.orEmpty()
    )
    @Volatile private var decoderMode: DecoderMode = initialDecoderMode
    @Volatile private var voInUse: String = if (initialGpuNext) "gpu-next" else "gpu"
    @Volatile private var currentDeband = initialDeband
    @Volatile private var currentInterpolation = initialInterpolation
    @Volatile private var currentSpeed = 1f
    @Volatile private var currentGain = 100
    @Volatile private var currentTransform = VideoTransform()
    @Volatile private var currentEq = VideoEq()
    @Volatile private var currentStyle = SubStyle()

    private var surfaceView: SurfaceView? = null
    private var holderCallback: SurfaceHolder.Callback? = null
    @Volatile private var surfaceReady = false
    @Volatile private var surfaceAttached = false

    @Volatile private var pendingSpec: MediaSpec? = null
    @Volatile private var pendingStartPosMs: Long = 0L
    @Volatile private var pendingStartPaused: Boolean = false
    @Volatile private var needsLoadWhenSurfaceReady: Boolean = false
    private val pendingSubtitles = mutableListOf<ExternalSubtitleSpec>()

    @Volatile private var videoCodecName: String? = null
    @Volatile private var hwdecActiveName: String? = null
    @Volatile private var videoPrimaries: String = ""
    @Volatile private var videoGamma: String = ""
    @Volatile private var videoWidth: Int = 0
    @Volatile private var videoHeight: Int = 0
    @Volatile private var videoRotate: Int = 0

    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runMpvAsync { mpv.setPropertyDouble("volume", (currentGain * 0.35).coerceIn(10.0, 200.0)) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runMpvAsync { mpv.setPropertyDouble("volume", currentGain.toDouble()) }
            }
        }
    }

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _tracks = MutableStateFlow(TrackInfo())
    override val tracks: StateFlow<TrackInfo> = _tracks.asStateFlow()

    private val _subtitleText = MutableStateFlow<String?>(null)
    override val subtitleText: StateFlow<String?> = _subtitleText.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    init {
        initMpv()
    }

    private fun initMpv() {
        synchronized(MPV_GLOBAL_LOCK) {
            ensureAssetsCopied(appContext)
            mpv.create(appContext)
            mpv.setOptionString("config", "yes")
            mpv.setOptionString("config-dir", appContext.filesDir.path)
            mpv.setOptionString("gpu-shader-cache-dir", appContext.cacheDir.path)
            mpv.setOptionString("icc-cache-dir", appContext.cacheDir.path)
            mpv.setOptionString("profile", "fast")
            mpv.setOptionString("vo", voInUse)
            mpv.setOptionString("gpu-context", "android")
            mpv.setOptionString("opengl-es", "yes")
            mpv.setOptionString("hwdec", MpvOptions.hwdecStringFor(decoderMode, hardwareHwdecSupported))
            mpv.setOptionString("hwdec-codecs", HWDEC_CODECS)
            mpv.setOptionString("ao", "audiotrack,opensles")
            mpv.setOptionString("audio-set-media-role", "yes")
            mpv.setOptionString("volume-max", "200")
            mpv.setOptionString("demuxer-max-bytes", "${64 * 1024 * 1024}")
            mpv.setOptionString("demuxer-max-back-bytes", "${64 * 1024 * 1024}")
            mpv.setOptionString("sub-auto", "no")
            mpv.setOptionString("keep-open", "yes")
            mpv.setOptionString("save-position-on-quit", "no")
            mpv.setOptionString("force-window", "no")
            mpv.setOptionString("idle", "once")
            if (currentDeband) {
                mpv.setOptionString("deband", "yes")
            }
            if (currentInterpolation) {
                mpv.setOptionString("video-sync", "display-resample")
                mpv.setOptionString("interpolation", "yes")
            }
            runCatching {
                val refresh = ContextCompat.getDisplayOrDefault(appContext).mode.refreshRate
                if (refresh > 1f) {
                    mpv.setOptionString("display-fps-override", refresh.toString())
                }
            }

            mpv.init()
            mpv.addObserver(this)
            observeProperties()
            initialized = true
        }
    }

    private inline fun runMpvAsync(crossinline block: () -> Unit) {
        if (released || !initialized) return
        runCatching {
            mpvExecutor.execute {
                if (!released && initialized) {
                    runCatching { block() }.onFailure { Log.w(TAG, "MPV command failed", it) }
                }
            }
        }
    }

    private fun observeProperties() {
        val props = arrayOf(
            "time-pos" to MPV.mpvFormat.MPV_FORMAT_INT64,
            "duration/full" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "pause" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "paused-for-cache" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "eof-reached" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "speed" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "track-list" to MPV.mpvFormat.MPV_FORMAT_NONE,
            "chapter-list" to MPV.mpvFormat.MPV_FORMAT_NONE,
            "video-params/w" to MPV.mpvFormat.MPV_FORMAT_INT64,
            "video-params/h" to MPV.mpvFormat.MPV_FORMAT_INT64,
            "video-params/rotate" to MPV.mpvFormat.MPV_FORMAT_INT64,
            "video-params/primaries" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "video-params/gamma" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "container-fps" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "hwdec-current" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "video-codec" to MPV.mpvFormat.MPV_FORMAT_STRING
        )
        props.forEach { (name, fmt) -> mpv.observeProperty(name, fmt) }
    }

    // ── PlayerEngine 接口实现 ────────────────────────────────────────────

    override fun attachSurface(surface: VideoSurface?) {
        val newView = surface?.nativeSurfaceView as? SurfaceView
        if (surfaceView === newView) return

        holderCallback?.let { cb ->
            surfaceView?.holder?.removeCallback(cb)
        }
        holderCallback = null
        surfaceView = newView
        surfaceReady = false

        if (newView == null) {
            detachMpvSurface()
            return
        }

        val cb = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (released || !initialized) return
                surfaceReady = true
                attachMpvSurface(holder)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (released || !initialized || width <= 0 || height <= 0) return
                runMpvAsync { mpv.setPropertyString("android-surface-size", "${width}x${height}") }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceReady = false
                detachMpvSurface()
            }
        }
        holderCallback = cb
        newView.holder.addCallback(cb)
        if (newView.holder.surface?.isValid == true) {
            surfaceReady = true
            attachMpvSurface(newView.holder)
        }
    }

    private fun attachMpvSurface(holder: SurfaceHolder) {
        if (released || !initialized) return
        if (surfaceAttached) return
        mpv.attachSurface(holder.surface)
        surfaceAttached = true
        val w = surfaceView?.width ?: 0
        val h = surfaceView?.height ?: 0
        if (w > 0 && h > 0) {
            runMpvAsync { mpv.setPropertyString("android-surface-size", "${w}x$h") }
        }
        mpv.setOptionString("force-window", "yes")
        if (needsLoadWhenSurfaceReady && pendingSpec != null) {
            needsLoadWhenSurfaceReady = false
            loadCurrentSpec()
        } else {
            runMpvAsync { mpv.setPropertyString("vo", voInUse) }
        }
    }

    private fun detachMpvSurface() {
        if (!initialized || !surfaceAttached) return
        surfaceAttached = false
        runCatching {
            mpv.setPropertyString("vo", "null")
            mpv.setPropertyString("force-window", "no")
            mpv.detachSurface()
        }
    }

    override fun prepare(media: MediaSpec, startPositionMs: Long, startPaused: Boolean) {
        if (released || !initialized) return
        pendingSpec = media
        pendingStartPosMs = startPositionMs.coerceAtLeast(0L)
        pendingStartPaused = startPaused
        eofReached = false
        playbackActive = false
        videoCodecName = null
        hwdecActiveName = null
        videoPrimaries = ""
        videoGamma = ""
        _subtitleText.value = null
        _tracks.value = TrackInfo()
        _state.update {
            it.copy(
                status = Status.PREPARING,
                positionMs = pendingStartPosMs,
                activeDecoderName = null,
                hdr = HdrKind.NONE
            )
        }

        if (surfaceReady) {
            needsLoadWhenSurfaceReady = false
            loadCurrentSpec()
        } else {
            needsLoadWhenSurfaceReady = true
        }
    }

    private fun loadCurrentSpec() {
        val spec = pendingSpec ?: return
        if (released || !initialized) return
        val startPosMs = pendingStartPosMs
        val startPaused = pendingStartPaused
        if (!startPaused) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                requestAudioFocus()
            } else {
                mainHandler.post { if (!released) requestAudioFocus() }
            }
        }
        runMpvAsync {
            val resolvedPath = resolvePlayablePath(spec.uri)
            if (startPosMs > 0L) {
                mpv.setPropertyString("start", "%.3f".format(Locale.US, startPosMs / 1000.0))
            } else {
                mpv.setPropertyString("start", "none")
            }
            mpv.setPropertyBoolean("pause", startPaused)
            mpv.command("loadfile", resolvedPath, "replace")
        }
    }

    override fun play() {
        if (released || !initialized) return
        requestAudioFocus()
        val wasEof = eofReached
        eofReached = false
        runMpvAsync {
            if (wasEof) {
                mpv.command("seek", "0", "absolute+exact")
            }
            mpv.setPropertyBoolean("pause", false)
        }
    }

    override fun pause() {
        if (released || !initialized) return
        runMpvAsync { mpv.setPropertyBoolean("pause", true) }
    }

    override fun seekTo(positionMs: Long, mode: SeekMode) {
        if (released || !initialized) return
        val clampedMs = positionMs.coerceAtLeast(0L)
        val sec = clampedMs / 1000.0
        val flag = if (mode == SeekMode.KEYFRAME) "absolute+keyframes" else "absolute+exact"
        _state.update { it.copy(positionMs = clampedMs) }
        runMpvAsync { mpv.command("seek", "%.3f".format(Locale.US, sec), flag) }
    }

    override fun setSpeed(speed: Float) {
        currentSpeed = clampSpeed(speed)
        if (released || !initialized) return
        val target = currentSpeed.toDouble()
        runMpvAsync { mpv.setPropertyDouble("speed", target) }
    }

    override fun selectAudio(key: TrackKey?) {
        if (released || !initialized) return
        if (key == null) {
            runMpvAsync { mpv.setPropertyString("aid", "no") }
            return
        }
        val entry = _tracks.value.audio.firstOrNull {
            it.key.type == key.type && it.key.indexInType == key.indexInType
        }
        val id = entry?.engineId?.toIntOrNull() ?: (key.indexInType + 1)
        runMpvAsync { mpv.setPropertyInt("aid", id) }
    }

    override fun selectSubtitle(key: TrackKey?) {
        if (released || !initialized) return
        if (key == null) {
            runMpvAsync { mpv.setPropertyString("sid", "no") }
            return
        }
        val entry = _tracks.value.subtitles.firstOrNull {
            it.key.type == key.type && it.key.indexInType == key.indexInType
        }
        val id = entry?.engineId?.toIntOrNull() ?: (key.indexInType + 1)
        runMpvAsync { mpv.setPropertyInt("sid", id) }
    }

    override fun addExternalSubtitle(uri: String, language: String?, label: String?) {
        val spec = ExternalSubtitleSpec(uri = uri, language = language, label = label)
        synchronized(pendingSubtitles) { pendingSubtitles += spec }
        if (released || !initialized || !playbackActive) return
        runMpvAsync { mpv.command("sub-add", resolvePlayablePath(uri), "select") }
    }

    override fun replaceExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {
        val copy = synchronized(pendingSubtitles) {
            pendingSubtitles.clear()
            pendingSubtitles.addAll(subtitles)
            pendingSubtitles.toList()
        }
        if (released || !initialized || !playbackActive) return
        runMpvAsync {
            copy.forEachIndexed { idx, spec ->
                val mode = if (idx == 0) "select" else "auto"
                mpv.command("sub-add", resolvePlayablePath(spec.uri), mode)
            }
        }
    }

    override fun setSubtitleDelay(ms: Long) {
        if (released || !initialized) return
        runMpvAsync { mpv.setPropertyDouble("sub-delay", ms / 1000.0) }
    }

    override fun setAudioDelay(ms: Long) {
        if (released || !initialized) return
        runMpvAsync { mpv.setPropertyDouble("audio-delay", ms / 1000.0) }
    }

    override fun setSubtitleStyle(style: SubStyle) {
        currentStyle = style
        if (released || !initialized) return
        val scale = (style.fontSizeSp / 18f).coerceIn(0.5f, 2.5f).toDouble()
        val marginPos = (100 - (style.bottomMarginDp / 4.5f).toInt()).coerceIn(60, 100)
        val border = style.outlineWidthDp.toDouble()
        runMpvAsync {
            mpv.setPropertyDouble("sub-scale", scale)
            mpv.setPropertyInt("sub-pos", marginPos)
            mpv.setPropertyDouble("sub-border-size", border)
        }
    }

    override fun setVolumeGain(percent: Int) {
        currentGain = percent.coerceIn(0, 200)
        if (released || !initialized) return
        val vol = currentGain.toDouble()
        runMpvAsync { mpv.setPropertyDouble("volume", vol) }
    }

    override fun setVideoTransform(transform: VideoTransform) {
        currentTransform = transform
        if (released || !initialized) return
        runMpvAsync {
            when (transform.aspectMode) {
                AspectMode.FIT -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("video-unscaled", "no")
                    mpv.setPropertyString("video-aspect-override", "-1")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.FILL -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("video-unscaled", "no")
                    mpv.setPropertyString("video-aspect-override", "-1")
                    mpv.setPropertyDouble("panscan", 1.0)
                }
                AspectMode.STRETCH -> {
                    mpv.setPropertyString("keepaspect", "no")
                    mpv.setPropertyString("video-unscaled", "no")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.ORIGINAL -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("video-unscaled", "yes")
                    mpv.setPropertyString("video-aspect-override", "-1")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.RATIO_16_9 -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("video-unscaled", "no")
                    mpv.setPropertyString("video-aspect-override", "16:9")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
                AspectMode.RATIO_4_3 -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("video-unscaled", "no")
                    mpv.setPropertyString("video-aspect-override", "4:3")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
            }
        }
    }

    override fun setVideoEq(eq: VideoEq) {
        val clean = eq.clamped()
        currentEq = clean
        if (released || !initialized) return
        runMpvAsync {
            mpv.setPropertyInt("brightness", clean.brightness)
            mpv.setPropertyInt("contrast", clean.contrast)
            mpv.setPropertyInt("saturation", clean.saturation)
            mpv.setPropertyInt("gamma", clean.gamma)
        }
    }

    override fun setDeband(enabled: Boolean) {
        currentDeband = enabled
        if (released || !initialized) return
        runMpvAsync { mpv.setPropertyBoolean("deband", enabled) }
    }

    override fun setInterpolation(enabled: Boolean) {
        currentInterpolation = enabled
        if (released || !initialized) return
        runMpvAsync {
            mpv.setPropertyString("video-sync", if (enabled) "display-resample" else "audio")
            mpv.setPropertyBoolean("interpolation", enabled)
        }
    }

    override fun setGpuNext(enabled: Boolean) {
        val nextVo = if (enabled) "gpu-next" else "gpu"
        if (nextVo == voInUse) return
        voInUse = nextVo
        if (released || !initialized || !surfaceReady) return
        runMpvAsync { mpv.setPropertyString("vo", nextVo) }
    }

    override fun seekToChapter(index: Int) {
        if (released || !initialized || index < 0) return
        runMpvAsync { mpv.setPropertyInt("chapter", index) }
    }

    override fun setDecoderMode(mode: DecoderMode) {
        decoderMode = mode
        if (released || !initialized) return
        runMpvAsync {
            mpv.setPropertyString("hwdec", MpvOptions.hwdecStringFor(mode, hardwareHwdecSupported))
            hwdecActiveName = runCatching { mpv.getPropertyString("hwdec-current") }.getOrNull()
            refreshActiveDecoderLabelFromCache()
        }
    }

    override suspend fun screenshot(includeSubtitles: Boolean): ImageData? {
        if (released || !initialized) return null
        val bitmap = captureSurfaceView()
            ?: withContext(Dispatchers.IO) { runCatching { mpv.grabThumbnail(1920) }.getOrNull() }
            ?: return null
        val width = bitmap.width
        val height = bitmap.height
        val bytes = withContext(Dispatchers.Default) {
            try {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
        return ImageData(bytes, width, height, "image/jpeg")
    }

    override fun release() {
        if (released) return
        released = true
        mainHandler.removeCallbacksAndMessages(null)
        abandonAudioFocus()
        holderCallback?.let { cb -> surfaceView?.holder?.removeCallback(cb) }
        holderCallback = null
        surfaceView = null
        mpvExecutor.shutdownNow()
        runCatching { mpvExecutor.awaitTermination(500, TimeUnit.MILLISECONDS) }
        synchronized(MPV_GLOBAL_LOCK) {
            if (initialized) {
                runCatching { mpv.removeObserver(this) }
                detachMpvSurface()
                runCatching { mpv.destroy() }
                initialized = false
            }
        }
        scope.cancel()
    }

    // ── MPV.EventObserver ───────────────────────────────────────────────

    override fun eventProperty(property: String) {
        if (released) return
        when (property) {
            "track-list" -> runMpvAsync { refreshTracksSync() }
            "chapter-list" -> runMpvAsync { refreshChaptersSync() }
        }
    }

    override fun eventProperty(property: String, value: Long) {
        if (released) return
        when (property) {
            "time-pos" -> {
                val posMs = (value * 1000L).coerceAtLeast(0L)
                _state.update { it.copy(positionMs = posMs) }
            }
            "video-params/w" -> {
                videoWidth = value.toInt()
                updateVideoSizeFromCache()
            }
            "video-params/h" -> {
                videoHeight = value.toInt()
                updateVideoSizeFromCache()
            }
            "video-params/rotate" -> {
                videoRotate = value.toInt()
                updateVideoSizeFromCache()
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        if (released) return
        when (property) {
            "pause" -> {
                pausedFlag = value
                updatePlaybackStatus()
            }
            "paused-for-cache" -> {
                if (value) _state.update { it.copy(status = Status.BUFFERING) }
                else updatePlaybackStatus()
            }
            "eof-reached" -> {
                eofReached = value
                if (value) {
                    _state.update { it.copy(status = Status.ENDED) }
                    _events.tryEmit(EngineEvent.Ended)
                }
            }
        }
    }

    override fun eventProperty(property: String, value: String) {
        if (released) return
        when (property) {
            "hwdec-current" -> {
                hwdecActiveName = value
                refreshActiveDecoderLabelFromCache()
            }
            "video-codec" -> {
                videoCodecName = value
                refreshActiveDecoderLabelFromCache()
            }
            "video-params/primaries" -> {
                videoPrimaries = value
                refreshHdrKindFromCache()
            }
            "video-params/gamma" -> {
                videoGamma = value
                refreshHdrKindFromCache()
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        if (released) return
        when (property) {
            "duration/full" -> {
                val durMs = if (value > 0) (value * 1000.0).toLong() else -1L
                _state.update { it.copy(durationMs = durMs) }
            }
            "speed" -> _state.update { it.copy(speed = value.toFloat()) }
            "container-fps" -> {
                val fps = value.toFloat().takeIf { it > 1f }
                _state.update { it.copy(frameRate = fps) }
            }
        }
    }

    override fun eventProperty(property: String, value: MPVNode) {
        eventProperty(property)
    }

    override fun event(eventId: Int, data: MPVNode) {
        if (released) return
        when (eventId) {
            MPV.mpvEvent.MPV_EVENT_START_FILE -> {
                _state.update { it.copy(status = Status.BUFFERING) }
            }
            MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                playbackActive = true
                eofReached = false
                updatePlaybackStatus()
                val subsToAdd = synchronized(pendingSubtitles) { pendingSubtitles.toList() }
                runMpvAsync {
                    subsToAdd.forEachIndexed { idx, spec ->
                        mpv.command("sub-add", resolvePlayablePath(spec.uri), if (idx == 0) "select" else "auto")
                    }
                    refreshTracksSync()
                    refreshChaptersSync()
                    refreshActiveDecoderLabelSync()
                }
            }
            MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                updatePlaybackStatus()
                runMpvAsync { refreshActiveDecoderLabelSync() }
            }
            MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                // 注意：KEEP-OPEN 模式下正常播完会由 eof-reached=true 触发；
                // 若加载尚未开始即结束且时长无效，多半是源或解封装异常
                if (!playbackActive && !eofReached) {
                    _state.update { it.copy(status = Status.ERROR) }
                    _events.tryEmit(
                        EngineEvent.Error(
                            kind = EngineErrorKind.UNSUPPORTED_FORMAT,
                            message = "MPV unable to open media"
                        )
                    )
                }
            }
        }
    }

    // ── 内部状态同步与解析 ──────────────────────────────────────────────

    private fun updatePlaybackStatus() {
        val next = when {
            eofReached -> Status.ENDED
            !playbackActive -> Status.PREPARING
            pausedFlag -> Status.PAUSED
            else -> Status.PLAYING
        }
        _state.update { it.copy(status = next) }
    }

    private fun updateVideoSizeFromCache() {
        val w = videoWidth
        val h = videoHeight
        if (w <= 0 || h <= 0) return
        val size = if (videoRotate % 180 == 90) h to w else w to h
        _state.update { it.copy(videoSize = size) }
    }

    private fun refreshHdrKindFromCache() {
        val gamma = videoGamma
        val primaries = videoPrimaries
        val hdr = when {
            gamma.contains("pq", ignoreCase = true) || primaries.contains("bt.2020", ignoreCase = true) -> HdrKind.HDR10
            gamma.contains("hlg", ignoreCase = true) -> HdrKind.HLG
            else -> HdrKind.NONE
        }
        _state.update { it.copy(hdr = hdr) }
    }

    private fun refreshActiveDecoderLabelFromCache() {
        val label = MpvOptions.formatDecoderLabel(hwdecActiveName, videoCodecName)
        _state.update { it.copy(activeDecoderName = label) }
    }

    private fun refreshActiveDecoderLabelSync() {
        if (released || !initialized) return
        if (hwdecActiveName == null) {
            hwdecActiveName = runCatching { mpv.getPropertyString("hwdec-current") }.getOrNull()
        }
        if (videoCodecName == null) {
            videoCodecName = runCatching { mpv.getPropertyString("video-codec") }.getOrNull()
        }
        refreshActiveDecoderLabelFromCache()
    }

    private fun refreshTracksSync() {
        if (released || !initialized) return
        val count = runCatching { mpv.getPropertyInt("track-list/count") ?: 0 }.getOrDefault(0)
        val audio = mutableListOf<TrackEntry>()
        val subs = mutableListOf<TrackEntry>()
        var audioIndex = 0
        var subIndex = 0

        for (i in 0 until count) {
            val type = mpv.getPropertyString("track-list/$i/type") ?: continue
            val mpvId = mpv.getPropertyInt("track-list/$i/id") ?: continue
            val lang = mpv.getPropertyString("track-list/$i/lang")
            val title = mpv.getPropertyString("track-list/$i/title")
            val codec = mpv.getPropertyString("track-list/$i/codec")
            val selected = mpv.getPropertyBoolean("track-list/$i/selected") == true
            val external = mpv.getPropertyBoolean("track-list/$i/external") == true

            when (type) {
                "audio" -> audio += TrackEntry(
                    key = TrackKey(
                        type = TrackType.AUDIO,
                        language = lang,
                        label = title,
                        codec = codec,
                        indexInType = audioIndex++
                    ),
                    selected = selected,
                    engineId = mpvId.toString()
                )
                "sub" -> subs += TrackEntry(
                    key = TrackKey(
                        type = TrackType.SUBTITLE,
                        language = lang,
                        label = title,
                        codec = codec,
                        indexInType = subIndex++,
                        isExternal = external
                    ),
                    selected = selected,
                    engineId = mpvId.toString()
                )
            }
        }
        _tracks.update { it.copy(audio = audio, subtitles = subs) }
    }

    private fun refreshChaptersSync() {
        if (released || !initialized) return
        val count = runCatching { mpv.getPropertyInt("chapter-list/count") ?: 0 }.getOrDefault(0)
        val list = mutableListOf<Chapter>()
        for (i in 0 until count) {
            val title = mpv.getPropertyString("chapter-list/$i/title")
            val timeSec = mpv.getPropertyDouble("chapter-list/$i/time") ?: 0.0
            list += Chapter(title = title, startMs = (timeSec * 1000.0).toLong().coerceAtLeast(0L))
        }
        _tracks.update { it.copy(chapters = list) }
    }

    private fun resolvePlayablePath(uriString: String): String {
        val uri = Uri.parse(uriString)
        return when (uri.scheme?.lowercase()) {
            null, "" -> uriString
            "file" -> uri.path ?: uriString
            "content" -> resolveContentUri(uri)
            else -> uriString
        }
    }

    private fun resolveContentUri(uri: Uri): String {
        val resolver = appContext.contentResolver
        runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val real = Utils.findRealPath(pfd.fd)
                if (!real.isNullOrBlank() && File(real).canRead()) {
                    return real
                }
            }
        }
        // 回退使用 fdclose://（mpv 在读取完毕后自动 close fd）
        runCatching {
            val detached = resolver.openFileDescriptor(uri, "r")?.detachFd()
            if (detached != null && detached >= 0) {
                return "fdclose://$detached"
            }
        }.onFailure { e ->
            Log.w(TAG, "Failed to open content FD for $uri", e)
        }
        return uri.toString()
    }

    private suspend fun captureSurfaceView(): Bitmap? {
        val view = surfaceView ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        return suspendCancellableCoroutine<Bitmap?> { cont ->
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(
                    view,
                    bmp,
                    { res ->
                        if (res == PixelCopy.SUCCESS) cont.resume(bmp)
                        else {
                            bmp.recycle()
                            cont.resume(null)
                        }
                    },
                    mainHandler
                )
            } catch (_: Exception) {
                bmp.recycle()
                cont.resume(null)
            }
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        if (!noisyRegistered) {
            noisyRegistered = true
            ContextCompat.registerReceiver(
                appContext,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun abandonAudioFocus() {
        if (noisyRegistered) {
            noisyRegistered = false
            runCatching { appContext.unregisterReceiver(noisyReceiver) }
        }
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(audioFocusListener) }
        }
    }

    companion object {
        private const val TAG = "MpvEngine"
        private const val HWDEC_CODECS = "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1"
        private val MPV_GLOBAL_LOCK = Any()

        @Volatile
        private var assetsCopied = false

        private fun ensureAssetsCopied(context: Context) {
            if (assetsCopied) return
            // Keep the flag false after a failed copy so a later engine
            // creation can retry instead of permanently using incomplete assets.
            if (runCatching { Utils.copyAssets(context) }.isSuccess) {
                assetsCopied = true
            }
        }
    }
}

internal object MpvOptions {
    fun isHardwareMediaCodecReliable(
        hardware: String,
        device: String,
        product: String,
        fingerprint: String
    ): Boolean {
        val hw = hardware.lowercase(Locale.US)
        val dev = device.lowercase(Locale.US)
        val prod = product.lowercase(Locale.US)
        val fp = fingerprint.lowercase(Locale.US)
        val isEmulator = hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            dev.startsWith("emu") ||
            prod.contains("sdk_gphone") ||
            prod.contains("emulator") ||
            fp.startsWith("generic")
        return !isEmulator
    }

    fun hwdecStringFor(mode: DecoderMode, hardwareSupported: Boolean = true): String {
        if (!hardwareSupported) return "no"
        return when (mode) {
            DecoderMode.AUTO -> "mediacodec-copy"
            DecoderMode.HW -> "mediacodec,mediacodec-copy"
            DecoderMode.SW -> "no"
        }
    }

    fun formatDecoderLabel(hwdecCurrent: String?, videoCodec: String?): String {
        val hw = hwdecCurrent?.trim().orEmpty()
        val codecPart = videoCodec?.trim()?.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
        return if (hw.isNotEmpty() && hw != "no") {
            "mpv · $hw$codecPart"
        } else {
            "mpv · FFmpeg SW$codecPart"
        }
    }
}
