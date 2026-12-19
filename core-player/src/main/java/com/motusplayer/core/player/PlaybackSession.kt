package com.motusplayer.core.player

import android.content.Context
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EffectivePrefs
import com.motusplayer.core.model.EngineContext
import com.motusplayer.core.model.EngineErrorKind
import com.motusplayer.core.model.EngineEvent
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.ExternalSubtitleSpec
import com.motusplayer.core.model.FallbackAction
import com.motusplayer.core.model.FallbackPolicy
import com.motusplayer.core.model.ImageData
import com.motusplayer.core.model.MediaSpec
import com.motusplayer.core.model.PlaybackState
import com.motusplayer.core.model.PlayerEngine
import com.motusplayer.core.model.SeekMode
import com.motusplayer.core.model.Status
import com.motusplayer.core.model.SubStyle
import com.motusplayer.core.model.TrackInfo
import com.motusplayer.core.model.TrackKey
import com.motusplayer.core.model.VideoEq
import com.motusplayer.core.model.VideoSurface
import com.motusplayer.core.model.VideoTransform
import com.motusplayer.core.model.resolveEngine
import com.motusplayer.core.model.withoutProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 播放会话对外暴露的完整状态。
 */
data class SessionState(
    val engineKind: EngineKind = EngineKind.MPV,
    val decoderMode: DecoderMode = DecoderMode.AUTO,
    val playback: PlaybackState = PlaybackState(),
    val tracks: TrackInfo = TrackInfo(),
    val subtitleText: String? = null,
    val videoEq: VideoEq = VideoEq(),
    val deband: Boolean = false,
    val interpolation: Boolean = false,
    val audioDelayMs: Long = 0L,
    /** 一次性提示（切换内核、回退软解等），由 UI 消费后清除 */
    val message: String? = null,
    /** 正在切换内核（UI 只显示一次提示，不重建 Activity，§8.1） */
    val switching: Boolean = false,
    val errorKind: EngineErrorKind? = null
)

/**
 * 高频播放进度（与 [SessionState] 分离以避免整页重组，见 `PlaybackSession.position`）。
 */
data class PositionTick(
    val positionMs: Long = 0L,
    val bufferedMs: Long = 0L
)

/**
 * 播放会话（§8.1 的原子切换流程 + 状态聚合）。
 *
 * 职责边界：
 * - 只依赖 [PlayerEngine] 抽象，不感知具体内核；
 * - 不持有 Activity / Compose 引用，Surface 由 UI 通过 [attachSurface] 注入；
 * - 续播落库由调用方（ViewModel）负责，本类只提供 [positionMs] 与事件。
 */
class PlaybackSession(
    private val context: Context,
    private val onEngineBound: ((PlayerEngine?) -> Unit)? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engineManager = EngineManager(context)

    private var engine: PlayerEngine? = null
    private var eventJob: Job? = null
    private var restoreTrackJob: Job? = null
    private var surface: VideoSurface? = null

    private var currentSpec: MediaSpec? = null
    private var currentPrefs: EffectivePrefs? = null
    private var currentStyle: SubStyle = SubStyle()
    private var currentGain: Int = 100
    private var currentAspect: AspectMode = AspectMode.FIT

    private var triedOtherEngine = false
    private var triedSystemFallback = false
    private var lastDecoderMode: DecoderMode = DecoderMode.AUTO
    private var lastSubtitleUris: List<String> = emptyList()
    private var currentGpuNext: Boolean = false
    private var currentDeband: Boolean = false
    private var currentInterpolation: Boolean = false
    private var currentEq: VideoEq = VideoEq()
    private var currentAudioDelayMs: Long = 0L

    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state

    /**
     * 高频播放位置（§性能：与 [state] 分离）。
     *
     * `positionMs`/`bufferedMs` 由内核以 4Hz（Media3 250ms ticker）到 1Hz（mpv time-pos）
     * 更新。若把它们并入 [state]，每次位置变化都会产生新的 [SessionState]，
     * 导致订阅 [state] 的整个播放页重组（实测 Media3 下 4Hz、单次组合 4–7ms）。
     *
     * 因此 [state] 中的 `playback` 只保留低频字段（status/duration/videoSize/hdr 等），
     * 位置相关字段由本 Flow 独立推送，UI 仅让进度条等必要节点订阅。
     */
    private val _position = MutableStateFlow(PositionTick())
    val position: StateFlow<PositionTick> = _position

    val mpvAvailable: Boolean get() = engineManager.mpvAvailable

    // ── 打开媒体 ────────────────────────────────────────────────────────

    /**
     * 打开媒体。引擎选择走 [resolveEngine] 纯函数（§8.1）。
     *
     * @param subtitleUris 已由 SubtitleLoader 准备好的外挂字幕（UTF-8 缓存文件）
     */
    fun open(
        spec: MediaSpec,
        prefs: EffectivePrefs,
        startPositionMs: Long,
        engineContext: EngineContext = EngineContext(),
        subtitleUris: List<String> = emptyList(),
        style: SubStyle = SubStyle(),
        gainPercent: Int = 100,
        mpvGpuNext: Boolean = false,
        mpvDeband: Boolean = false,
        mpvInterpolation: Boolean = false
    ) {
        currentSpec = spec
        currentPrefs = prefs
        currentStyle = style
        currentGain = gainPercent
        currentAspect = prefs.aspectMode
        lastDecoderMode = prefs.decoder
        triedOtherEngine = false
        triedSystemFallback = false
        lastSubtitleUris = subtitleUris
        currentGpuNext = mpvGpuNext
        currentDeband = mpvDeband
        currentInterpolation = mpvInterpolation
        currentEq = VideoEq()
        currentAudioDelayMs = prefs.audioDelayMs
        _state.value = _state.value.copy(
            videoEq = currentEq,
            deband = currentDeband,
            interpolation = currentInterpolation,
            audioDelayMs = currentAudioDelayMs
        )

        val kind = resolveEngine(prefs, engineContext, mpvAvailable)
        startEngine(
            kind = kind,
            spec = spec,
            prefs = prefs,
            startPositionMs = startPositionMs,
            subtitleUris = subtitleUris
        )
    }

    private fun startEngine(
        kind: EngineKind,
        spec: MediaSpec,
        prefs: EffectivePrefs,
        startPositionMs: Long,
        subtitleUris: List<String>
    ) {
        restoreTrackJob?.cancel()
        eventJob?.cancel()
        // Detach the old engine before creating the replacement. If creation fails,
        // retaining a released instance would let callers send commands to a dead
        // engine and would leave the session reporting stale playback state.
        val previousEngine = engine
        engine = null
        previousEngine?.release()

        val created = runCatching {
            engineManager.create(
                kind = kind,
                decoder = prefs.decoder,
                mpvGpuNext = currentGpuNext,
                mpvDeband = currentDeband,
                mpvInterpolation = currentInterpolation
            )
        }.getOrElse {
            _state.value = _state.value.copy(
                message = it.message ?: context.getString(R.string.session_engine_unavailable),
                errorKind = EngineErrorKind.UNKNOWN
            )
            return
        }

        engine = created
        created.attachSurface(surface)
        created.setSpeed(prefs.speed)
        created.setSubtitleStyle(currentStyle)
        created.setVolumeGain(currentGain)
        created.setVideoTransform(VideoTransform(aspectMode = currentAspect))
        created.setVideoEq(currentEq)
        if (currentAudioDelayMs != 0L) created.setAudioDelay(currentAudioDelayMs)

        subtitleUris.forEachIndexed { index, uri ->
            created.addExternalSubtitle(
                uri,
                language = null,
                label = context.getString(R.string.session_subtitle_label, index + 1)
            )
        }

        created.prepare(spec, startPositionMs, startPaused = false)

        observeEngine(created)
        onEngineBound?.invoke(created)
        _state.value = _state.value.copy(
            engineKind = created.kind,
            decoderMode = prefs.decoder,
            switching = false,
            errorKind = null
        )
    }

    private fun observeEngine(target: PlayerEngine) {
        eventJob = scope.launch {
            launch {
                combine(
                    target.state,
                    target.tracks,
                    target.subtitleText
                ) { playback, tracks, subtitle ->
                    Triple(playback, tracks, subtitle)
                }.collect { (playback, tracks, subtitle) ->
                    // 高频位置字段单独推送，避免把 4Hz 的 positionMs 灌进 SessionState
                    _position.value = PositionTick(
                        positionMs = playback.positionMs,
                        bufferedMs = playback.bufferedMs
                    )

                    // 低频字段：只有真正变化时才发布新 SessionState
                    val next = _state.value.copy(
                        playback = playback.withoutProgress(),
                        tracks = tracks,
                        subtitleText = subtitle
                    )
                    if (next != _state.value) {
                        _state.value = next
                    }
                }
            }
            launch {
                target.events.collect { event -> handleEvent(target, event) }
            }
        }
    }

    private fun handleEvent(target: PlayerEngine, event: EngineEvent) {
        when (event) {
            is EngineEvent.Error -> {
                if (target.kind == EngineKind.MEDIA3 &&
                    !triedSystemFallback &&
                    event.kind == EngineErrorKind.UNSUPPORTED_FORMAT
                ) {
                    switchToSystemEngine(target)
                    return
                }

                val action = FallbackPolicy.decide(
                    current = target.kind,
                    error = event.kind,
                    alreadyTriedOther = triedOtherEngine,
                    otherEngineAvailable = mpvAvailable
                )
                when (action) {
                    FallbackAction.SWITCH_ENGINE -> {
                        triedOtherEngine = true
                        switchEngine(target)
                    }

                    FallbackAction.RETRY_SOFTWARE -> {
                        if (lastDecoderMode != DecoderMode.SW) {
                            lastDecoderMode = DecoderMode.SW
                            _state.value = _state.value.copy(
                                decoderMode = DecoderMode.SW,
                                errorKind = null,
                                message = context.getString(R.string.session_retry_software)
                            )
                            target.setDecoderMode(DecoderMode.SW)
                        } else if (target.kind == EngineKind.MEDIA3 && !triedSystemFallback) {
                            switchToSystemEngine(target)
                        } else {
                            _state.value = _state.value.copy(
                                errorKind = event.kind,
                                message = context.getString(R.string.session_playback_failed, event.message)
                            )
                        }
                    }

                    FallbackAction.SHOW_ERROR -> {
                        if (target.kind == EngineKind.MEDIA3 && !triedSystemFallback && event.kind.isEngineFatal) {
                            switchToSystemEngine(target)
                        } else {
                            _state.value = _state.value.copy(
                                errorKind = event.kind,
                                message = context.getString(R.string.session_playback_failed, event.message)
                            )
                        }
                    }
                }
            }

            EngineEvent.Ended -> Unit   // 由 UI 根据 status == ENDED 处理连播/循环

            is EngineEvent.TracksChanged -> Unit

            is EngineEvent.VideoFormatChanged -> Unit

            is EngineEvent.EngineSpecific -> Unit
        }
    }

    private fun switchToSystemEngine(from: PlayerEngine) {
        val spec = currentSpec ?: return
        val prefs = currentPrefs ?: return
        triedSystemFallback = true
        val startPos = from.state.value.positionMs.coerceAtLeast(0L)
        startEngine(
            kind = EngineKind.SYSTEM,
            spec = spec,
            prefs = prefs.copy(decoder = lastDecoderMode),
            startPositionMs = startPos,
            subtitleUris = emptyList()
        )
        _state.value = _state.value.copy(
            errorKind = null,
            message = context.getString(R.string.session_fallback_system)
        )
    }

    fun retryWithSystemEngine() {
        val current = engine
        if (current != null && current.kind != EngineKind.SYSTEM) {
            switchToSystemEngine(current)
        } else {
            val spec = currentSpec ?: return
            val prefs = currentPrefs ?: return
            triedSystemFallback = true
            startEngine(
                kind = EngineKind.SYSTEM,
                spec = spec,
                prefs = prefs.copy(decoder = lastDecoderMode),
                startPositionMs = positionMs.coerceAtLeast(0L),
                subtitleUris = emptyList()
            )
        }
    }

    /** 原子切换内核（§8.1 五步流程） */
    private fun switchEngine(from: PlayerEngine) {
        val spec = currentSpec ?: return
        val prefs = currentPrefs ?: return

        val snapshot = from.state.value
        val audioKey = from.tracks.value.audio.firstOrNull { it.selected }?.key
        val subtitleKey = from.tracks.value.subtitles.firstOrNull { it.selected }?.key

        _state.value = _state.value.copy(
            switching = true,
            message = context.getString(R.string.session_switching_engine)
        )

        val nextKind = if (from.kind == EngineKind.MEDIA3) EngineKind.MPV else EngineKind.MEDIA3
        if (nextKind == EngineKind.MPV && !mpvAvailable) {
            _state.value = _state.value.copy(
                switching = false,
                message = context.getString(R.string.session_fallback_unavailable)
            )
            return
        }

        startEngine(
            kind = nextKind,
            spec = spec,
            prefs = prefs,
            startPositionMs = snapshot.positionMs,
            subtitleUris = lastSubtitleUris
        )

        // 等待新内核进入 READY/PLAYING 且轨道列表就绪后恢复轨道选择
        val activeEngine = engine
        restoreTrackJob = scope.launch {
            if (activeEngine != null) {
                withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                    activeEngine.state.first { it.status == Status.READY || it.status == Status.PLAYING }
                }
                if (activeEngine.tracks.value.audio.isEmpty() && activeEngine.tracks.value.subtitles.isEmpty()) {
                    withTimeoutOrNull(1_000L) {
                        activeEngine.tracks.first { it.audio.isNotEmpty() || it.subtitles.isNotEmpty() }
                    }
                }
                audioKey?.let { activeEngine.selectAudio(it) }
                subtitleKey?.let { activeEngine.selectSubtitle(it) }
            }
            _state.value = _state.value.copy(switching = false, message = null)
        }
    }

    /** 用户手动切换内核（MPV / Media3 / SYSTEM）并保留当前进度 */
    fun switchEngineExplicit(targetKind: EngineKind) {
        val spec = currentSpec ?: return
        val prefs = currentPrefs ?: return
        val resolvedTarget = if (targetKind == EngineKind.MPV && !mpvAvailable) {
            EngineKind.MEDIA3
        } else {
            targetKind
        }
        val current = engine
        if (current?.kind == resolvedTarget) return
        val startPos = current?.state?.value?.positionMs?.coerceAtLeast(0L) ?: positionMs.coerceAtLeast(0L)
        triedOtherEngine = false
        triedSystemFallback = false
        startEngine(
            kind = resolvedTarget,
            spec = spec,
            prefs = prefs.copy(decoder = lastDecoderMode),
            startPositionMs = startPos,
            subtitleUris = lastSubtitleUris
        )
    }

    // ── 转发给内核 ──────────────────────────────────────────────────────

    fun attachSurface(surface: VideoSurface?) {
        this.surface = surface
        engine?.attachSurface(surface)
    }

    fun play() = engine?.play()

    fun pause() = engine?.pause()

    fun togglePlayPause() {
        val status = _state.value.playback.status
        if (status == com.motusplayer.core.model.Status.PLAYING) pause() else play()
    }

    fun seekTo(positionMs: Long, mode: SeekMode = SeekMode.EXACT) {
        engine?.seekTo(positionMs, mode)
        notifySessionSeeked()
    }

    fun seekRelative(deltaMs: Long) {
        val duration = durationMs.let { if (it > 0) it else Long.MAX_VALUE }
        // 位置来自高频 Flow（_state.playback.positionMs 恒为 0）
        engine?.seekTo((positionMs + deltaMs).coerceIn(0L, duration), SeekMode.EXACT)
        notifySessionSeeked()
    }

    /**
     * seek 不改变 status / duration / speed，[EngineSessionPlayer] 的签名去重会把它当作
     * 无变化的事件丢掉，结果是通知栏、车机、蓝牙耳机的进度停在旧位置。
     * 这里显式通知适配器重建一次快照。
     */
    private fun notifySessionSeeked() {
        PlaybackCoordinatorRegistry.instance?.sessionPlayer?.refresh()
    }

    fun setSpeed(speed: Float) = engine?.setSpeed(speed)

    fun selectAudio(key: TrackKey?) = engine?.selectAudio(key)

    fun selectSubtitle(key: TrackKey?) = engine?.selectSubtitle(key)

    fun addExternalSubtitle(uri: String, language: String?, label: String?) {
        lastSubtitleUris = lastSubtitleUris + uri
        engine?.addExternalSubtitle(uri, language, label)
    }

    fun replaceExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {
        // Keep the session snapshot in sync so automatic and explicit engine
        // switches re-attach the currently active external subtitles.
        lastSubtitleUris = subtitles.map(ExternalSubtitleSpec::uri)
        engine?.replaceExternalSubtitles(subtitles)
    }

    fun setSubtitleDelay(ms: Long) = engine?.setSubtitleDelay(ms)

    fun setAudioDelay(ms: Long) {
        val clamped = ms.coerceIn(-5_000L, 5_000L)
        currentAudioDelayMs = clamped
        _state.value = _state.value.copy(audioDelayMs = clamped)
        engine?.setAudioDelay(clamped)
    }

    fun setVideoEq(eq: VideoEq) {
        val clean = eq.clamped()
        currentEq = clean
        _state.value = _state.value.copy(videoEq = clean)
        engine?.setVideoEq(clean)
    }

    fun setDeband(enabled: Boolean) {
        currentDeband = enabled
        _state.value = _state.value.copy(deband = enabled)
        engine?.setDeband(enabled)
    }

    fun setInterpolation(enabled: Boolean) {
        currentInterpolation = enabled
        _state.value = _state.value.copy(interpolation = enabled)
        engine?.setInterpolation(enabled)
    }

    fun seekToChapter(index: Int) = engine?.seekToChapter(index)

    fun setSubtitleStyle(style: SubStyle) {
        currentStyle = style
        engine?.setSubtitleStyle(style)
    }

    fun setVolumeGain(percent: Int) {
        currentGain = percent
        engine?.setVolumeGain(percent)
    }

    fun setAspectMode(mode: AspectMode) {
        currentAspect = mode
        engine?.setVideoTransform(VideoTransform(aspectMode = mode))
    }

    fun setDecoderMode(mode: DecoderMode) {
        lastDecoderMode = mode
        _state.value = _state.value.copy(decoderMode = mode, errorKind = null, message = null)
        val current = engine
        if (current != null && current.kind == EngineKind.SYSTEM) {
            val spec = currentSpec ?: return
            val prefs = currentPrefs ?: return
            startEngine(
                kind = EngineKind.MEDIA3,
                spec = spec,
                prefs = prefs.copy(decoder = mode),
                startPositionMs = positionMs.coerceAtLeast(0L),
                subtitleUris = lastSubtitleUris
            )
        } else {
            current?.setDecoderMode(mode)
        }
    }

    suspend fun screenshot(includeSubtitles: Boolean): ImageData? =
        engine?.screenshot(includeSubtitles)

    /** 当前播放位置（用于续播落库）。高频值走独立 Flow，避免整页重组。 */
    val positionMs: Long get() = _position.value.positionMs

    val durationMs: Long get() = _state.value.playback.durationMs

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null, errorKind = null)
    }

    fun release() {
        restoreTrackJob?.cancel()
        eventJob?.cancel()
        onEngineBound?.invoke(null)
        engine?.release()
        engine = null
        scope.cancel()
    }

    private companion object {
        private const val RESTORE_TIMEOUT_MS = 5_000L
    }
}
