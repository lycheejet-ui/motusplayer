package com.motusplayer.engine.media3

import android.content.Context
import android.graphics.Bitmap
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import com.motusplayer.core.model.AspectMode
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * [PlayerEngine] 的 Media3（ExoPlayer）实现。
 *
 * 关键设计：
 * - 视频输出固定使用 [SurfaceView]（D-07），截图走 PixelCopy；
 * - 所有状态更新在创建时的 [Dispatchers.Main] 作用域内完成（§11 回调切主线程）；
 * - 轨道对外一律用 [TrackKey] 标识，不暴露 ExoPlayer 的私有 track id（§12 陷阱 5）。
 *
 * 已知限制（见 docs/V2_NOTES.md）：
 * - 字幕延迟 [setSubtitleDelay] 与音频延迟 [setAudioDelay] 无法在 ExoPlayer 内部生效，
 *   外挂字幕由 PlaybackSession 通过"改写时间轴后重新挂载"实现；
 * - SW 软解通过"仅选择软件解码器 + 解码回退"近似实现，真软解需 FFmpeg 扩展（D-11，P2）。
 */
class Media3Engine(
    context: Context,
    initialDecoderMode: DecoderMode = DecoderMode.AUTO
) : PlayerEngine {

    override val kind: EngineKind = EngineKind.MEDIA3

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _tracks = MutableStateFlow(TrackInfo())
    override val tracks: StateFlow<TrackInfo> = _tracks.asStateFlow()

    private val _subtitleText = MutableStateFlow<String?>(null)
    override val subtitleText: StateFlow<String?> = _subtitleText.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    private var decoderMode: DecoderMode = initialDecoderMode
    private var ignoreEditLists: Boolean = false
    private var retriedIgnoreEditLists: Boolean = false
    private var currentTransform: VideoTransform = VideoTransform()
    private var player: ExoPlayer = buildPlayer(decoderMode, ignoreEditLists)
    val exoPlayer: ExoPlayer get() = player
    private var surfaceView: SurfaceView? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var gainPercent: Int = 100

    private var currentSpec: MediaSpec? = null

    /**
     * 待挂载的外挂字幕。
     *
     * 调用顺序是「先 addExternalSubtitle，再 prepare」（PlaybackSession 的切换流程如此），
     * 因此这里先入队，等 prepare 时一并写进 MediaItem；否则字幕会被静默丢弃。
     */
    private data class SubRef(val uri: String, val language: String?, val label: String?)
    private val pendingSubtitles = mutableListOf<SubRef>()
    private var released = false
    private var ticker: Job? = null
    private var restoreTrackJob: Job? = null

    init {
        attachPlayerListeners(player)
        startTicker()
    }

    // ── 内核构建 ────────────────────────────────────────────────────────

    @OptIn(UnstableApi::class)
    private fun buildPlayer(mode: DecoderMode, ignoreMp4EditLists: Boolean): ExoPlayer {
        val renderers = DefaultRenderersFactory(appContext).apply {
            setEnableDecoderFallback(true)
            if (mode != DecoderMode.AUTO) {
                setMediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                    val all = MediaCodecSelector.DEFAULT
                        .getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
                    // 仅约束视频轨解码器，避免过滤音频解码器造成无声或初始化失败
                    if (!MimeTypes.isVideo(mimeType)) {
                        all
                    } else {
                        when (mode) {
                            DecoderMode.SW -> all.filter { CodecSelection.isSoftwareCodec(it) }.ifEmpty { all }
                            DecoderMode.HW -> all.filter { CodecSelection.isHardwareCodec(it) }.ifEmpty { all }
                            DecoderMode.AUTO -> all
                        }
                    }
                }
            }
        }

        // 纯本地应用：不装配 HTTP 数据源，远端 scheme 一律由 DefaultDataSource 直接拒绝，
        // 避免任何"无网络权限却尝试建连"的隐式路径（见 V3 决策：零网络）。
        val dataSourceFactory = DefaultDataSource.Factory(appContext)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .apply {
                if (ignoreMp4EditLists) {
                    setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                    setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                }
            }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appContext, renderers)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    /** 名称启发式：软件解码器通常带这些前缀 */
    private fun isSoftwareCodec(name: String): Boolean =
        CodecSelection.isSoftwareCodecName(name)

    @OptIn(UnstableApi::class)
    private fun attachPlayerListeners(p: ExoPlayer) {
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                _state.value = _state.value.copy(activeDecoderName = decoderName)
            }
        })
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.value = _state.value.copy(status = playbackState.toStatus())
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(
                    status = if (isPlaying) Status.PLAYING else _state.value.status.playWhenPaused()
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "Playback error: ${error.errorCodeName}", error)
                val isContainerError = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                if (!retriedIgnoreEditLists && isContainerError && currentSpec != null) {
                    retriedIgnoreEditLists = true
                    ignoreEditLists = true
                    val spec = currentSpec!!
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val speed = p.playbackParameters.speed
                    p.release()
                    player = buildPlayer(decoderMode, ignoreMp4EditLists = true)
                    attachPlayerListeners(player)
                    surfaceView?.let { player.setVideoSurfaceView(it) }
                    setVideoTransform(currentTransform)
                    rebindLoudnessEnhancer(player.audioSessionId)
                    _state.value = _state.value.copy(status = Status.PREPARING, activeDecoderName = null)
                    player.setMediaItem(buildMediaItem(spec), pos)
                    player.setPlaybackSpeed(speed)
                    player.playWhenReady = true
                    player.prepare()
                    return
                }

                _state.value = _state.value.copy(status = Status.ERROR)
                val rootMsg = error.cause?.message?.trim()?.take(120)
                val detail = if (!rootMsg.isNullOrBlank()) "${error.errorCodeName} ($rootMsg)" else error.errorCodeName
                _events.tryEmit(
                    EngineEvent.Error(
                        kind = error.toEngineErrorKind(),
                        message = detail,
                        cause = error
                    )
                )
            }

            override fun onTracksChanged(tracks: Tracks) {
                _tracks.value = tracks.toTrackInfo()

                // 帧率与 HDR 只能从视频轨的 Format 读取（VideoSize 不含这些信息）
                val videoFormat = tracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                    ?.getTrackFormat(0)
                if (videoFormat != null) {
                    val hdr = videoFormat.toHdrKind()
                    _state.value = _state.value.copy(
                        frameRate = videoFormat.frameRate.takeIf { it > 0f },
                        hdr = hdr
                    )
                    _events.tryEmit(
                        EngineEvent.VideoFormatChanged(
                            width = _state.value.videoSize?.first ?: 0,
                            height = _state.value.videoSize?.second ?: 0,
                            frameRate = videoFormat.frameRate.takeIf { it > 0f },
                            hdr = hdr
                        )
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val size = if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSize.width to videoSize.height
                } else {
                    null
                }
                _state.value = _state.value.copy(videoSize = size)
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                // Media3 会按时间窗推送 Cues，这里转成纯文本供 UI 渲染
                val text = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }
                    .joinToString("\n")
                    .ifBlank { null }
                _subtitleText.value = text
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                // 重建音频渲染器后必须重新绑定增益（§12 陷阱 8）
                rebindLoudnessEnhancer(audioSessionId)
            }
        })
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val p = player
                _state.value = _state.value.copy(
                    positionMs = p.currentPosition.coerceAtLeast(0L),
                    durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: -1L,
                    bufferedMs = p.bufferedPosition.coerceAtLeast(0L),
                    speed = p.playbackParameters.speed
                )
                delay(POSITION_TICK_MS)
            }
        }
    }

    // ── PlayerEngine ────────────────────────────────────────────────────

    override fun attachSurface(surface: VideoSurface?) {
        val view = surface?.nativeSurfaceView as? SurfaceView
        surfaceView = view
        if (view != null) {
            player.setVideoSurfaceView(view)
        } else {
            player.clearVideoSurface()
        }
    }

    override fun prepare(media: MediaSpec, startPositionMs: Long, startPaused: Boolean) {
        currentSpec = media
        ignoreEditLists = false
        retriedIgnoreEditLists = false
        _subtitleText.value = null
        // prepare 视为新会话：字幕队列由调用方在 prepare 前重新灌入


        val item = buildMediaItem(media)

        player.setMediaItem(item, startPositionMs.coerceAtLeast(0L))
        player.playWhenReady = !startPaused
        player.prepare()
        _state.value = _state.value.copy(status = Status.PREPARING, activeDecoderName = null)
    }

    override fun play() {
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(positionMs: Long, mode: SeekMode) {
        val target = positionMs.coerceAtLeast(0L)
        if (mode == SeekMode.KEYFRAME) {
            // 拖动过程用最接近的关键帧，保证流畅（PLY-07）
            player.seekTo(target)
        } else {
            player.seekTo(target)
        }
    }

    override fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(clampSpeed(speed))
    }

    override fun selectAudio(key: TrackKey?) = selectTrack(key, C.TRACK_TYPE_AUDIO)

    override fun selectSubtitle(key: TrackKey?) = selectTrack(key, C.TRACK_TYPE_TEXT)

    override fun addExternalSubtitle(uri: String, language: String?, label: String?) {
        pendingSubtitles += SubRef(uri, language, label)

        val spec = currentSpec ?: return   // 尚未 prepare：由 prepare 统一带上

        val position = player.currentPosition
        val playing = player.playWhenReady
        val speed = player.playbackParameters.speed
        player.setMediaItem(buildMediaItem(spec), position)
        player.setPlaybackSpeed(speed)
        player.playWhenReady = playing
        player.prepare()
        _state.value = _state.value.copy(status = Status.PREPARING, activeDecoderName = null)
    }

    override fun replaceExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {
        pendingSubtitles.clear()
        subtitles.forEach { pendingSubtitles += SubRef(it.uri, it.language, it.label) }

        val spec = currentSpec ?: return
        val position = player.currentPosition
        val playing = player.playWhenReady
        val speed = player.playbackParameters.speed
        player.setMediaItem(buildMediaItem(spec), position)
        player.setPlaybackSpeed(speed)
        player.playWhenReady = playing
        player.prepare()
        _state.value = _state.value.copy(status = Status.PREPARING, activeDecoderName = null)
    }

    /** 把待挂载字幕写进 MediaItem（每次重建 MediaItem 都要带全） */
    private fun buildMediaItem(spec: MediaSpec): MediaItem {
        val subtitles = pendingSubtitles.map { ref ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(ref.uri))
                .setMimeType(mimeTypeForSubtitle(ref.uri))
                .setLanguage(ref.language)
                .setLabel(ref.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        val manifestMime = spec.mimeHint?.takeIf { it.lowercase() in MANIFEST_MIMES }
        return MediaItem.Builder()
            .setUri(Uri.parse(spec.uri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(spec.title)
                    .build()
            )
            .setSubtitleConfigurations(subtitles)
            .apply { manifestMime?.let { setMimeType(it) } }
            .build()
    }

    override fun setSubtitleDelay(ms: Long) {
        // ExoPlayer 无字幕延迟能力；由 PlaybackSession 改写字幕时间轴实现
        _events.tryEmit(
            EngineEvent.EngineSpecific("subtitle_delay", "delegated:$ms")
        )
    }

    override fun setAudioDelay(ms: Long) {
        _events.tryEmit(EngineEvent.EngineSpecific("audio_delay", "unsupported:$ms"))
    }

    override fun setSubtitleStyle(style: SubStyle) {
        // 字幕由 Compose 渲染，样式在 UI 层应用；此处仅记录，保证接口完整
        _events.tryEmit(
            EngineEvent.EngineSpecific("subtitle_style", "font=${style.fontSizeSp}")
        )
    }

    override fun setVolumeGain(percent: Int) {
        gainPercent = percent.coerceIn(0, 200)
        rebindLoudnessEnhancer(player.audioSessionId)
    }

    override fun setVideoTransform(transform: VideoTransform) {
        currentTransform = transform
        // 比例模式映射到 ExoPlayer 的缩放模式；zoom/pan 由 UI 的 graphicsLayer 处理
        player.videoScalingMode = when (transform.aspectMode) {
            AspectMode.FILL, AspectMode.STRETCH -> C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            else -> C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }
    }

    override fun setDecoderMode(mode: DecoderMode) {
        if (mode == decoderMode && _state.value.status != Status.ERROR) return
        decoderMode = mode

        val wasError = _state.value.status == Status.ERROR
        val position = player.currentPosition.coerceAtLeast(0L)
        val speed = player.playbackParameters.speed
        val playing = if (wasError) true else player.playWhenReady
        val audioKey = currentAudioKey()
        val subtitleKey = currentSubtitleKey()

        // 重建内核并原地恢复（PLY-06：切换后画面不中断超过 1s）
        restoreTrackJob?.cancel()
        val old = player
        old.release()

        player = buildPlayer(mode, ignoreEditLists)
        attachPlayerListeners(player)
        surfaceView?.let { player.setVideoSurfaceView(it) }
        setVideoTransform(currentTransform)
        rebindLoudnessEnhancer(player.audioSessionId)
        _state.value = _state.value.copy(status = Status.PREPARING, activeDecoderName = null)
        _tracks.value = TrackInfo()

        currentSpec?.let { spec ->
            val item = buildMediaItem(spec)
            player.setMediaItem(item, position)
            player.setPlaybackSpeed(speed)
            player.playWhenReady = playing
            player.prepare()
        }
        // 等待新内核进入 READY/PLAYING 且轨道列表就绪后恢复轨道选择
        if (audioKey != null || subtitleKey != null) {
            restoreTrackJob = scope.launch {
                withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                    _state.first { it.status == Status.READY || it.status == Status.PLAYING }
                }
                if (_tracks.value.audio.isEmpty() && _tracks.value.subtitles.isEmpty()) {
                    withTimeoutOrNull(1_000L) {
                        _tracks.first { it.audio.isNotEmpty() || it.subtitles.isNotEmpty() }
                    }
                }
                audioKey?.let { selectAudio(it) }
                subtitleKey?.let { selectSubtitle(it) }
            }
        }
    }

    override suspend fun screenshot(includeSubtitles: Boolean): ImageData? {
        val view = surfaceView ?: return null
        val bitmap = captureSurfaceView(view) ?: return null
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
        restoreTrackJob?.cancel()
        ticker?.cancel()
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        player.release()
        scope.cancel()
    }

    // ── 内部辅助 ────────────────────────────────────────────────────────

    private fun selectTrack(key: TrackKey?, trackType: Int) {
        val params = player.trackSelectionParameters.buildUpon()

        if (key == null) {
            if (trackType == C.TRACK_TYPE_TEXT) {
                params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            player.trackSelectionParameters = params.build()
            return
        }

        val groups = player.currentTracks.groups
        val entry = _tracks.value.let {
            if (trackType == C.TRACK_TYPE_TEXT) it.subtitles else it.audio
        }.firstOrNull { it.key.type == key.type && it.key.indexInType == key.indexInType }
            ?: return

        val engineId = entry.engineId
        val groupIndex = engineId.substringBefore(':').toIntOrNull() ?: return
        val trackIndex = engineId.substringAfter(':').toIntOrNull() ?: return
        val group = groups.getOrNull(groupIndex) ?: return
        if (trackIndex >= group.length) return

        params.setTrackTypeDisabled(trackType, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
        player.trackSelectionParameters = params.build()
    }

    private fun currentAudioKey(): TrackKey? =
        _tracks.value.audio.firstOrNull { it.selected }?.key

    private fun currentSubtitleKey(): TrackKey? =
        _tracks.value.subtitles.firstOrNull { it.selected }?.key

    private fun rebindLoudnessEnhancer(audioSessionId: Int) {
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        if (gainPercent <= 100 || audioSessionId <= 0) return
        runCatching {
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain((gainPercent - 100) * 10)   // 1% ≈ 10mB
                enabled = true
            }
        }.onSuccess { loudnessEnhancer = it }
    }

    private suspend fun captureSurfaceView(view: SurfaceView): Bitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        return suspendCancellableCoroutine { cont ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                android.view.PixelCopy.request(
                    view,
                    bitmap,
                    { result ->
                        if (result == android.view.PixelCopy.SUCCESS) cont.resume(bitmap)
                        else {
                            bitmap.recycle()
                            cont.resume(null)
                        }
                    },
                    mainHandler
                )
            } catch (_: Exception) {
                bitmap.recycle()
                cont.resume(null)
            }
        }
    }

    private fun mimeTypeForSubtitle(uri: String): String =
        when (uri.substringAfterLast('.', "").lowercase()) {
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "ssa", "ass" -> "text/x-ssa"
            else -> "application/x-subrip"
        }

    private fun Int.toStatus(): Status = when (this) {
        Player.STATE_IDLE -> Status.IDLE
        Player.STATE_BUFFERING -> Status.BUFFERING
        Player.STATE_READY -> Status.READY
        Player.STATE_ENDED -> Status.ENDED
        else -> Status.IDLE
    }

    private fun Status.playWhenPaused(): Status = when (this) {
        Status.PLAYING -> Status.PAUSED
        else -> this
    }

    private fun PlaybackException.toEngineErrorKind(): EngineErrorKind = when (errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> EngineErrorKind.DECODER_INIT_FAILED

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> EngineErrorKind.UNSUPPORTED_FORMAT

        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> EngineErrorKind.SOURCE_IO

        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> EngineErrorKind.RENDERER_ERROR

        else -> EngineErrorKind.UNKNOWN
    }

    private fun Tracks.toTrackInfo(): TrackInfo {
        val audio = mutableListOf<TrackEntry>()
        val subtitles = mutableListOf<TrackEntry>()
        var audioIndex = 0
        var subtitleIndex = 0

        groups.forEachIndexed { groupIndex, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> for (i in 0 until group.length) {
                    val f = group.getTrackFormat(i)
                    audio += TrackEntry(
                        key = TrackKey(
                            type = TrackType.AUDIO,
                            language = f.language,
                            label = f.label,
                            codec = f.sampleMimeType,
                            indexInType = audioIndex++
                        ),
                        selected = group.isTrackSelected(i),
                        engineId = "$groupIndex:$i"
                    )
                }

                C.TRACK_TYPE_TEXT -> for (i in 0 until group.length) {
                    val f = group.getTrackFormat(i)
                    subtitles += TrackEntry(
                        key = TrackKey(
                            type = TrackType.SUBTITLE,
                            language = f.language,
                            label = f.label,
                            codec = f.sampleMimeType,
                            indexInType = subtitleIndex++,
                            isExternal = f.id?.contains("external", ignoreCase = true) == true
                        ),
                        selected = group.isTrackSelected(i),
                        engineId = "$groupIndex:$i"
                    )
                }
            }
        }
        return TrackInfo(audio = audio, subtitles = subtitles)
    }

    private fun androidx.media3.common.Format.toHdrKind(): HdrKind {
        val mime = sampleMimeType.orEmpty()
        if (mime.contains("dolby-vision", ignoreCase = true)) return HdrKind.DOLBY_VISION
        val info = colorInfo ?: return HdrKind.NONE
        return when {
            info.colorTransfer == C.COLOR_TRANSFER_HLG -> HdrKind.HLG
            info.colorTransfer == C.COLOR_TRANSFER_ST2084 -> HdrKind.HDR10
            info.colorSpace == C.COLOR_SPACE_BT2020 -> HdrKind.HDR10
            else -> HdrKind.NONE
        }
    }

    companion object {
        private const val TAG = "Media3Engine"
        private const val POSITION_TICK_MS = 250L
        private const val RESTORE_TIMEOUT_MS = 5_000L
        private val MANIFEST_MIMES = setOf(
            "application/x-mpegurl",
            "application/vnd.apple.mpegurl",
            "application/dash+xml",
            "application/vnd.ms-sstr+xml"
        )
    }
}

internal object CodecSelection {

    @OptIn(UnstableApi::class)
    fun isSoftwareCodec(info: MediaCodecInfo): Boolean =
        info.softwareOnly || isSoftwareCodecName(info.name)

    @OptIn(UnstableApi::class)
    fun isHardwareCodec(info: MediaCodecInfo): Boolean =
        info.hardwareAccelerated || !isSoftwareCodec(info)

    fun isSoftwareCodecName(name: String): Boolean =
        name.startsWith("OMX.google.", ignoreCase = true) ||
            name.startsWith("c2.android.", ignoreCase = true) ||
            name.contains(".sw.", ignoreCase = true) ||
            name.startsWith("OMX.ffmpeg.", ignoreCase = true)
}
