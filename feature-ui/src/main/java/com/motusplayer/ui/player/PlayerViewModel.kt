package com.motusplayer.ui.player

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.view.SurfaceView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EffectivePrefs
import com.motusplayer.core.model.EndedBehavior
import com.motusplayer.core.model.EngineContext
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.ExternalSubtitleSpec
import com.motusplayer.core.model.FilePrefs
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.MediaSpec
import com.motusplayer.core.model.PreparedSubtitle
import com.motusplayer.core.model.ResumeRules
import com.motusplayer.core.model.SleepTimerOption
import com.motusplayer.core.model.Status
import com.motusplayer.core.model.SubStyle
import com.motusplayer.core.model.SubtitleDiscovery
import com.motusplayer.core.model.TrackKey
import com.motusplayer.core.model.VideoEq
import com.motusplayer.core.player.AppIoScope
import com.motusplayer.core.player.PlaybackCoordinator
import com.motusplayer.core.player.PlaybackServiceController
import com.motusplayer.core.player.PlaybackSession
import com.motusplayer.core.player.PositionTick
import com.motusplayer.core.player.SessionState
import com.motusplayer.core.player.SleepTimerState
import com.motusplayer.core.player.SurfaceViewHandle
import com.motusplayer.library.MediaItem
import com.motusplayer.library.MediaRepository
import com.motusplayer.library.PrefsRepository
import com.motusplayer.library.SubtitleFacade
import com.motusplayer.settings.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 手动选取的外部字幕记录，便于调整延迟或编码时重新生成缓存 */
private data class ManualSubSource(
    val uriString: String,
    val displayName: String
)

/**
 * 播放页 ViewModel。
 *
 * 职责：把媒体条目、三层偏好、外部字幕、睡眠定时、后台 MediaSession 协调连接起来；
 * 严格不 import 任何 `engine-*` 或 `:source`（§5.2）。
 */
class PlayerViewModel(
    application: Application,
    private val mediaRepository: MediaRepository,
    private val prefsRepository: PrefsRepository,
    private val settingsRepository: SettingsRepository,
    private val subtitleFacade: SubtitleFacade,
    private val playbackCoordinator: PlaybackCoordinator,
    private val serviceController: PlaybackServiceController,
    private val appIoScope: AppIoScope = AppIoScope()
) : AndroidViewModel(application) {

    private val session = PlaybackSession(application) { engine ->
        playbackCoordinator.bindSession(
            engine = engine,
            onPause = { pause() },
            onNext = { playNext() },
            onPrevious = { playPrevious() }
        )
    }

    val sessionState: StateFlow<SessionState> = session.state

    /**
     * 高频播放进度（4Hz/1Hz），与 [sessionState] 分离。
     * 只有进度条等真正需要逐帧刷新的节点订阅它，避免整个播放页被位置更新驱动重组。
     */
    val positionState: StateFlow<PositionTick> = session.position

    val settings: StateFlow<GlobalSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, GlobalSettings())

    val sleepTimer: StateFlow<SleepTimerState> = playbackCoordinator.sleepTimer

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _currentMedia = MutableStateFlow<MediaItem?>(null)
    val currentMedia: StateFlow<MediaItem?> = _currentMedia.asStateFlow()

    private val _playlist = MutableStateFlow<List<MediaItem>>(emptyList())
    val playlist: StateFlow<List<MediaItem>> = _playlist.asStateFlow()

    private val _preparedSubtitles = MutableStateFlow<List<PreparedSubtitle>>(emptyList())
    val preparedSubtitles: StateFlow<List<PreparedSubtitle>> = _preparedSubtitles.asStateFlow()

    private val _subtitleDelayMs = MutableStateFlow(0L)
    val subtitleDelayMs: StateFlow<Long> = _subtitleDelayMs.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _aspectMode = MutableStateFlow(AspectMode.FIT)
    val aspectMode: StateFlow<AspectMode> = _aspectMode.asStateFlow()

    private val _volumeGainPercent = MutableStateFlow(100)
    val volumeGainPercent: StateFlow<Int> = _volumeGainPercent.asStateFlow()

    private var mediaId: Long = -1L
    private var media: MediaItem? = null
    private var currentExternalUri: String? = null
    private val manualSubSources = mutableListOf<ManualSubSource>()
    private var saveJob: Job? = null
    private var currentSpeed: Float = 1f

    init {
        viewModelScope.launch {
            settings.collect { s ->
                playbackCoordinator.backgroundAudioEnabled = s.backgroundAudio
            }
        }
    }

    // ── 打开媒体 ────────────────────────────────────────────────────────

    fun open(targetId: Long) {
        if (this.mediaId == targetId) return
        viewModelScope.launch {
            persistProgress()
            val item = mediaRepository.findById(targetId) ?: return@launch
            mediaId = targetId
            media = item
            currentExternalUri = null
            manualSubSources.clear()
            _currentMedia.value = item
            _title.value = item.displayName
            playbackCoordinator.updateNowPlaying(item.displayName, item.playableUri)

            val siblings = mediaRepository.orderedSiblings(item)
            _playlist.value = siblings
            val idx = siblings.indexOfFirst { it.id == item.id }
            playbackCoordinator.hasPreviousEpisode = idx > 0
            playbackCoordinator.hasNextEpisode = idx >= 0 && idx + 1 < siblings.size

            val global = settingsRepository.current()
            val prefs = prefsRepository.effective(targetId, item.sourceId, item.folderPath, global)
            val startPosition = if (global.resumeEnabled) mediaRepository.startPosition(targetId) else 0L

            _aspectMode.value = prefs.aspectMode
            _volumeGainPercent.value = global.audioGainPercent.coerceIn(100, 200)
            _subtitleDelayMs.value = prefs.subtitleDelayMs
            val prepared = loadAllSubtitles(item, global, prefs.subtitleLang, prefs.subtitleDelayMs)
            _preparedSubtitles.value = prepared

            session.open(
                spec = MediaSpec(
                    uri = item.playableUri,
                    title = item.displayName,
                    sourceId = item.sourceId,
                    relativePath = item.folderPath,
                    mimeHint = item.mimeType
                ),
                prefs = prefs,
                startPositionMs = startPosition,
                engineContext = EngineContext(hasAssEffectSubtitle = false),
                subtitleUris = prepared.map { it.uri },
                style = global.toSubStyle(),
                gainPercent = global.audioGainPercent,
                mpvGpuNext = global.mpvGpuNext,
                mpvDeband = global.mpvDeband,
                mpvInterpolation = global.mpvInterpolation
            )
            currentSpeed = prefs.speed
            serviceController.ensureConnected()
            startProgressLoop()
        }
    }

    /** 打开本地外部文件（SAF 或其他 App“打开方式”传入的 content:// / file://） */
    fun openExternalUri(uriString: String) {
        if (currentExternalUri == uriString && mediaId <= 0L) return
        viewModelScope.launch {
            persistProgress()
            mediaId = -1L
            media = null
            currentExternalUri = uriString
            manualSubSources.clear()
            _currentMedia.value = null
            _playlist.value = emptyList()
            playbackCoordinator.hasPreviousEpisode = false
            playbackCoordinator.hasNextEpisode = false

            val displayName = resolveDisplayName(uriString)
            _title.value = displayName
            playbackCoordinator.updateNowPlaying(displayName, uriString)

            val global = settingsRepository.current()
            val prefs = EffectivePrefs(
                engine = global.engine,
                decoder = global.decoder,
                speed = global.speed,
                audioLang = global.audioLang,
                subtitleLang = global.subtitleLang,
                subtitleDelayMs = global.subtitleDelayMs,
                audioDelayMs = global.audioDelayMs,
                aspectMode = global.aspectMode
            )
            _aspectMode.value = global.aspectMode
            _volumeGainPercent.value = global.audioGainPercent.coerceIn(100, 200)
            _subtitleDelayMs.value = global.subtitleDelayMs
            _preparedSubtitles.value = emptyList()
            session.open(
                spec = MediaSpec(
                    uri = uriString,
                    title = displayName,
                    mimeHint = null
                ),
                prefs = prefs,
                startPositionMs = 0L,
                style = global.toSubStyle(),
                gainPercent = global.audioGainPercent,
                mpvGpuNext = global.mpvGpuNext,
                mpvDeband = global.mpvDeband,
                mpvInterpolation = global.mpvInterpolation
            )
            currentSpeed = prefs.speed
            serviceController.ensureConnected()
        }
    }

    fun playEpisode(targetId: Long) {
        if (targetId <= 0L || targetId == mediaId) return
        open(targetId)
    }

    fun playNext() {
        val current = media ?: return
        viewModelScope.launch {
            val next = mediaRepository.nextInPlaylist(current) ?: return@launch
            open(next.id)
        }
    }

    fun playPrevious() {
        val current = media ?: return
        viewModelScope.launch {
            val prev = mediaRepository.previousEpisode(current) ?: return@launch
            open(prev.id)
        }
    }

    // ── 字幕 ────────────────────────────────────────────────────────────

    /** 手动加载本地外挂字幕（SAF） */
    fun addManualSubtitle(uriString: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val name = resolveDisplayName(uriString)
            val source = ManualSubSource(uriString, name)
            manualSubSources.removeAll { it.uriString == uriString }
            manualSubSources += source

            val global = settingsRepository.current()
            val delay = _subtitleDelayMs.value
            val preparedSingle = subtitleFacade.prepareExternalUri(
                uriString = uriString,
                displayName = name,
                delayMs = delay,
                charsetOverride = global.subtitleEncodingOverride
            )
            if (preparedSingle == null) {
                manualSubSources.remove(source)
                onDone(null)
                return@launch
            }
            rebuildAllExternalSubtitles()
            onDone(name)
        }
    }

    fun setSubtitleDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _subtitleDelayMs.value = clamped
        if (sessionState.value.engineKind == EngineKind.MPV) {
            // libmpv 原生瞬时生效，无需重建缓存字幕文件
            session.setSubtitleDelay(clamped)
            return
        }
        viewModelScope.launch {
            rebuildAllExternalSubtitles()
        }
    }

    fun setAudioDelay(delayMs: Long) = session.setAudioDelay(delayMs)

    fun setVideoEq(eq: VideoEq) = session.setVideoEq(eq)

    fun setDeband(enabled: Boolean) = session.setDeband(enabled)

    fun setInterpolation(enabled: Boolean) = session.setInterpolation(enabled)

    fun seekToChapter(index: Int) = session.seekToChapter(index)

    fun switchEngine(kind: EngineKind) {
        session.switchEngineExplicit(kind)
        val id = mediaId
        if (id > 0L) {
            viewModelScope.launch {
                val existing = prefsRepository.filePrefs(id) ?: FilePrefs()
                prefsRepository.saveFilePrefs(id, existing.copy(engine = kind))
            }
        }
    }

    fun toggleQuickHwSw(): DecoderMode {
        val current = sessionState.value.decoderMode
        val next = if (current == DecoderMode.SW) DecoderMode.HW else DecoderMode.SW
        setDecoderMode(next)
        return next
    }

    fun setSubtitleEncoding(charset: String?) {
        viewModelScope.launch {
            settingsRepository.update {
                it.copy(subtitleEncodingOverride = charset?.takeIf { c -> c.isNotBlank() })
            }
            rebuildAllExternalSubtitles()
        }
    }

    fun setSubtitleFontSize(sp: Float) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(subtitleFontSizeSp = sp.coerceIn(12f, 36f)) }
            session.setSubtitleStyle(settingsRepository.current().toSubStyle())
        }
    }

    fun setSubtitleBottomMargin(dp: Float) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(subtitleBottomMarginDp = dp.coerceIn(8f, 200f)) }
            session.setSubtitleStyle(settingsRepository.current().toSubStyle())
        }
    }

    private suspend fun rebuildAllExternalSubtitles() {
        val global = settingsRepository.current()
        val delay = _subtitleDelayMs.value
        val item = media
        val autoSubs = if (item != null) {
            val prefs = prefsRepository.effective(item.id, item.sourceId, item.folderPath, global)
            loadAllSubtitles(item, global, prefs.subtitleLang, delay)
        } else {
            manualSubSources.mapNotNull { src ->
                subtitleFacade.prepareExternalUri(
                    uriString = src.uriString,
                    displayName = src.displayName,
                    delayMs = delay,
                    charsetOverride = global.subtitleEncodingOverride
                )
            }
        }
        _preparedSubtitles.value = autoSubs
        session.replaceExternalSubtitles(
            autoSubs.map {
                ExternalSubtitleSpec(uri = it.uri, language = it.language, label = it.displayName)
            }
        )
    }

    private suspend fun loadAllSubtitles(
        item: MediaItem,
        global: GlobalSettings,
        preferredLang: String?,
        delayMs: Long
    ): List<PreparedSubtitle> {
        val preference = buildList {
            preferredLang?.let { add(it) }
            addAll(SubtitleDiscovery.DEFAULT_LANGUAGE_PREFERENCE)
        }.distinct()

        val auto = subtitleFacade.prepareFor(
            item = item,
            delayMs = delayMs,
            charsetOverride = global.subtitleEncodingOverride,
            languagePreference = preference
        )
        val manual = manualSubSources.mapNotNull { src ->
            subtitleFacade.prepareExternalUri(
                uriString = src.uriString,
                displayName = src.displayName,
                delayMs = delayMs,
                charsetOverride = global.subtitleEncodingOverride
            )
        }
        return auto + manual
    }

    // ── 续播与前后台生命周期 ──────────────────────────────────────────

    private fun startProgressLoop() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            while (isActive) {
                delay(ResumeRules.SAVE_INTERVAL_MS)
                persistProgress()
            }
        }
    }

    private fun persistProgress() {
        val id = mediaId
        if (id <= 0L) return
        val position = session.positionMs
        val duration = session.durationMs
        if (position <= 0L || duration <= 0L) return
        appIoScope.scope.launch {
            runCatching { mediaRepository.saveProgress(id, position, duration) }
        }
    }

    fun saveNow() = persistProgress()

    fun onAppBackgrounded(inPip: Boolean) {
        saveNow()
        if (inPip) return
        val isPlaying = sessionState.value.playback.status == Status.PLAYING
        if (settings.value.backgroundAudio && isPlaying) {
            serviceController.promoteToBackgroundIfPlaying(true)
        } else if (!settings.value.backgroundAudio) {
            pause()
        }
    }

    // ── 截图 ────────────────────────────────────────────────────────────

    fun captureScreenshot(savedMsg: String, failedMsg: String) {
        viewModelScope.launch {
            val image = session.screenshot(includeSubtitles = false)
            if (image == null) {
                _toast.value = failedMsg
                return@launch
            }
            val saved = ScreenshotSaver.save(
                context = getApplication(),
                image = image,
                baseName = title.value.substringBeforeLast('.').ifBlank { "motus" }
            )
            _toast.value = if (saved) savedMsg else failedMsg
        }
    }

    // ── 控制转发 ────────────────────────────────────────────────────────

    fun attachSurface(view: SurfaceView?) {
        session.attachSurface(view?.let { SurfaceViewHandle(it) })
    }

    fun togglePlayPause() {
        session.togglePlayPause()
    }

    fun play() {
        session.play()
    }

    fun pause() {
        session.pause()
    }

    fun seekTo(positionMs: Long) = session.seekTo(positionMs)

    fun seekRelative(deltaMs: Long) = session.seekRelative(deltaMs)

    fun setSpeed(speed: Float) {
        currentSpeed = speed
        session.setSpeed(speed)
    }

    /** 长按临时倍速：不覆盖常规倍速，松手时可正确恢复 */
    fun setTemporarySpeed(speed: Float) {
        session.setSpeed(speed)
    }

    fun restoreNormalSpeed() {
        session.setSpeed(currentSpeed)
    }

    fun selectAudio(key: TrackKey?) = session.selectAudio(key)

    fun selectSubtitle(key: TrackKey?) = session.selectSubtitle(key)

    fun setAspectMode(mode: AspectMode) {
        _aspectMode.value = mode
        session.setAspectMode(mode)
    }

    fun setDecoderMode(mode: DecoderMode) {
        session.setDecoderMode(mode)
        val id = mediaId
        if (id > 0L) {
            viewModelScope.launch {
                val existing = prefsRepository.filePrefs(id) ?: FilePrefs()
                prefsRepository.saveFilePrefs(id, existing.copy(decoder = mode))
            }
        }
    }

    fun retryWithSystemEngine() = session.retryWithSystemEngine()

    fun setVolumeGain(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        _volumeGainPercent.value = clamped
        session.setVolumeGain(clamped)
    }

    fun setBackgroundAudio(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(backgroundAudio = enabled) }
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        playbackCoordinator.setSleepTimer(option)
    }

    /** 播放结束后决定：睡眠定时播完暂停 / 循环 / 下一集 / 停止 */
    suspend fun onEnded(): Long? {
        if (playbackCoordinator.consumeEndOfEpisodeSleep()) {
            return null
        }
        val global = settingsRepository.current()
        return when (global.endedBehavior) {
            EndedBehavior.LOOP -> {
                session.seekTo(0L)
                session.play()
                null
            }
            EndedBehavior.NEXT_EPISODE ->
                if (!global.autoNextEpisode) null
                else media?.let { mediaRepository.nextInPlaylist(it)?.id }
            EndedBehavior.STOP -> null
        }
    }

    fun showToast(message: String) {
        _toast.value = message
    }

    fun consumeMessage() = session.consumeMessage()

    fun consumeToast() {
        _toast.value = null
    }

    private fun resolveDisplayName(uriString: String): String {
        val uri = Uri.parse(uriString)
        runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Video" } ?: "Video"
    }

    override fun onCleared() {
        super.onCleared()
        persistProgress()
        saveJob?.cancel()
        session.release()
        serviceController.stop()
        subtitleFacade.clearCache()
    }
}

/** 把全局设置翻译成字幕样式（SUB-04） */
fun GlobalSettings.toSubStyle(): SubStyle = SubStyle(
    fontSizeSp = subtitleFontSizeSp,
    bottomMarginDp = subtitleBottomMarginDp,
    outlineWidthDp = subtitleOutlineWidthDp,
    bold = true
)
