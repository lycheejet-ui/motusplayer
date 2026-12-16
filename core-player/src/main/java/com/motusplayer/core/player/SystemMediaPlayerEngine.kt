package com.motusplayer.core.player

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineErrorKind
import com.motusplayer.core.model.EngineEvent
import com.motusplayer.core.model.EngineKind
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
import com.motusplayer.core.model.VideoSurface
import com.motusplayer.core.model.VideoTransform
import com.motusplayer.core.model.clampSpeed
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * 基于 Android 原生 [MediaPlayer] 的系统兼容内核（[EngineKind.SYSTEM]）。
 *
 * 当 Media3 严格容器解析器遇到厂商相机 MP4 的特殊 atom/时间线/轨道拒绝播放时，
 * 通过手机系统自带 Stagefright/NuPlayer 解封装与解码作为兼容兜底。
 */
class SystemMediaPlayerEngine(context: Context) : PlayerEngine {

    override val kind: EngineKind = EngineKind.SYSTEM

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _tracks = MutableStateFlow(TrackInfo())
    override val tracks: StateFlow<TrackInfo> = _tracks.asStateFlow()

    private val _subtitleText = MutableStateFlow<String?>(null)
    override val subtitleText: StateFlow<String?> = _subtitleText.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    private var player: MediaPlayer? = null
    private var prepared = false
    private var released = false
    private var startPausedOnPrepared = false
    private var pendingStartPosMs = 0L
    private var currentSpeed = 1f
    private var gainPercent = 100
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var ticker: Job? = null

    private var surfaceView: SurfaceView? = null
    private var holderCallback: SurfaceHolder.Callback? = null

    override fun attachSurface(surface: VideoSurface?) {
        val newView = surface?.nativeSurfaceView as? SurfaceView
        if (surfaceView === newView) return

        holderCallback?.let { cb ->
            surfaceView?.holder?.removeCallback(cb)
        }
        holderCallback = null
        surfaceView = newView

        if (newView == null) {
            runCatching { player?.setDisplay(null) }
            return
        }

        val cb = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                runCatching { player?.setDisplay(holder) }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                runCatching { player?.setDisplay(holder) }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                runCatching { player?.setDisplay(null) }
            }
        }
        holderCallback = cb
        newView.holder.addCallback(cb)
        if (newView.holder.surface?.isValid == true) {
            runCatching { player?.setDisplay(newView.holder) }
        }
    }

    override fun prepare(media: MediaSpec, startPositionMs: Long, startPaused: Boolean) {
        if (released) return
        ticker?.cancel()
        releasePlayerOnly()

        prepared = false
        startPausedOnPrepared = startPaused
        pendingStartPosMs = startPositionMs.coerceAtLeast(0L)
        _subtitleText.value = null
        _tracks.value = TrackInfo()
        _state.value = _state.value.copy(
            status = Status.PREPARING,
            positionMs = pendingStartPosMs,
            activeDecoderName = null
        )

        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            surfaceView?.holder?.takeIf { it.surface?.isValid == true }?.let { mp.setDisplay(it) }
            mp.setDataSource(appContext, Uri.parse(media.uri))

            mp.setOnPreparedListener { readyMp ->
                if (released || readyMp !== player) return@setOnPreparedListener
                prepared = true
                val dur = readyMp.duration.toLong().takeIf { it > 0L } ?: -1L
                val size = if (readyMp.videoWidth > 0 && readyMp.videoHeight > 0) {
                    readyMp.videoWidth to readyMp.videoHeight
                } else {
                    null
                }
                _state.value = _state.value.copy(
                    durationMs = dur,
                    videoSize = size,
                    activeDecoderName = appContext.getString(R.string.session_system_decoder_label)
                )
                refreshTracks(readyMp)
                rebindLoudnessEnhancer(readyMp.audioSessionId)
                if (currentSpeed != 1f) {
                    applySpeed(readyMp, currentSpeed)
                }
                if (pendingStartPosMs > 0L) {
                    seekCompat(readyMp, pendingStartPosMs, SeekMode.EXACT)
                }
                if (!startPausedOnPrepared) {
                    readyMp.start()
                    _state.value = _state.value.copy(status = Status.PLAYING)
                } else {
                    _state.value = _state.value.copy(status = Status.READY)
                }
                startTicker()
            }

            mp.setOnVideoSizeChangedListener { _, width, height ->
                if (width > 0 && height > 0) {
                    _state.value = _state.value.copy(videoSize = width to height)
                }
            }

            mp.setOnCompletionListener {
                _state.value = _state.value.copy(status = Status.ENDED)
                _events.tryEmit(EngineEvent.Ended)
            }

            mp.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "System MediaPlayer error: what=$what extra=$extra")
                prepared = false
                _state.value = _state.value.copy(status = Status.ERROR)
                _events.tryEmit(
                    EngineEvent.Error(
                        kind = EngineErrorKind.UNKNOWN,
                        message = "MediaPlayer ($what/$extra)"
                    )
                )
                true
            }

            mp.prepareAsync()
        }.onFailure { e ->
            Log.e(TAG, "System MediaPlayer prepare failed", e)
            prepared = false
            _state.value = _state.value.copy(status = Status.ERROR)
            _events.tryEmit(
                EngineEvent.Error(
                    kind = EngineErrorKind.UNKNOWN,
                    message = e.message ?: "MediaPlayer failed",
                    cause = e
                )
            )
        }
    }

    override fun play() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            mp.start()
            _state.value = _state.value.copy(status = Status.PLAYING)
        }
    }

    override fun pause() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            if (mp.isPlaying) mp.pause()
            _state.value = _state.value.copy(status = Status.PAUSED)
        }
    }

    override fun seekTo(positionMs: Long, mode: SeekMode) {
        val mp = player ?: return
        val target = positionMs.coerceAtLeast(0L)
        if (!prepared) {
            pendingStartPosMs = target
            return
        }
        seekCompat(mp, target, mode)
        _state.value = _state.value.copy(positionMs = target)
    }

    override fun setSpeed(speed: Float) {
        currentSpeed = clampSpeed(speed)
        _state.value = _state.value.copy(speed = currentSpeed)
        val mp = player ?: return
        if (prepared) applySpeed(mp, currentSpeed)
    }

    override fun selectAudio(key: TrackKey?) {
        val mp = player ?: return
        if (!prepared || key == null) return
        val entry = _tracks.value.audio.firstOrNull {
            it.key.type == key.type && it.key.indexInType == key.indexInType
        } ?: return
        val trackIdx = entry.engineId.toIntOrNull() ?: return
        runCatching {
            mp.selectTrack(trackIdx)
            refreshTracks(mp, selectedAudioEngineIdx = trackIdx)
        }
    }

    override fun selectSubtitle(key: TrackKey?) = Unit

    override fun addExternalSubtitle(uri: String, language: String?, label: String?) = Unit

    override fun setSubtitleDelay(ms: Long) = Unit

    override fun setAudioDelay(ms: Long) = Unit

    override fun setSubtitleStyle(style: SubStyle) = Unit

    override fun setVolumeGain(percent: Int) {
        gainPercent = percent.coerceIn(0, 200)
        val mp = player ?: return
        if (prepared) rebindLoudnessEnhancer(mp.audioSessionId)
    }

    override fun setVideoTransform(transform: VideoTransform) = Unit

    override fun setDecoderMode(mode: DecoderMode) = Unit

    override suspend fun screenshot(includeSubtitles: Boolean): ImageData? {
        val view = surfaceView ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        val bitmap = suspendCancellableCoroutine<Bitmap?> { cont ->
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(
                    view,
                    bmp,
                    { result ->
                        if (result == PixelCopy.SUCCESS) {
                            cont.resume(bmp)
                        } else {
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
        } ?: return null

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
        ticker?.cancel()
        holderCallback?.let { cb -> surfaceView?.holder?.removeCallback(cb) }
        holderCallback = null
        surfaceView = null
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        releasePlayerOnly()
        scope.cancel()
    }

    // ── 内部辅助 ────────────────────────────────────────────────────────

    private fun releasePlayerOnly() {
        val mp = player
        player = null
        prepared = false
        if (mp != null) {
            runCatching { mp.setDisplay(null) }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val mp = player
                if (mp != null && prepared) {
                    val pos = runCatching { mp.currentPosition.toLong().coerceAtLeast(0L) }.getOrNull()
                    val dur = runCatching { mp.duration.toLong().takeIf { it > 0L } }.getOrNull()
                    val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                    _state.value = _state.value.copy(
                        positionMs = pos ?: _state.value.positionMs,
                        durationMs = dur ?: _state.value.durationMs,
                        status = when {
                            playing -> Status.PLAYING
                            _state.value.status == Status.ENDED || _state.value.status == Status.ERROR -> _state.value.status
                            else -> Status.PAUSED
                        }
                    )
                }
                delay(POSITION_TICK_MS)
            }
        }
    }

    private fun seekCompat(mp: MediaPlayer, targetMs: Long, mode: SeekMode) {
        val flag = if (mode == SeekMode.KEYFRAME) {
            MediaPlayer.SEEK_CLOSEST_SYNC
        } else {
            MediaPlayer.SEEK_CLOSEST
        }
        mp.seekTo(targetMs, flag)
    }

    private fun applySpeed(mp: MediaPlayer, speed: Float) {
        runCatching {
            val wasPlaying = mp.isPlaying
            val params = PlaybackParams().setSpeed(speed)
            mp.playbackParams = params
            if (!wasPlaying && mp.isPlaying) mp.pause()
        }
    }

    private fun rebindLoudnessEnhancer(audioSessionId: Int) {
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        if (gainPercent <= 100 || audioSessionId <= 0) return
        runCatching {
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain((gainPercent - 100) * 10)
                enabled = true
            }
        }.onSuccess { loudnessEnhancer = it }
    }

    private fun refreshTracks(mp: MediaPlayer, selectedAudioEngineIdx: Int? = null) {
        val infos = runCatching { mp.trackInfo }.getOrNull() ?: return
        val selected = selectedAudioEngineIdx
            ?: runCatching { mp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) }.getOrDefault(-1)

        val audio = mutableListOf<TrackEntry>()
        var audioIndex = 0
        infos.forEachIndexed { idx, info ->
            if (info.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                audio += TrackEntry(
                    key = TrackKey(
                        type = TrackType.AUDIO,
                        language = info.language?.takeIf { it.isNotBlank() && it != "und" },
                        label = null,
                        codec = null,
                        indexInType = audioIndex++
                    ),
                    selected = idx == selected,
                    engineId = idx.toString()
                )
            }
        }
        _tracks.value = TrackInfo(audio = audio)
    }

    private companion object {
        private const val TAG = "SystemMediaPlayerEngine"
        private const val POSITION_TICK_MS = 250L
    }
}
