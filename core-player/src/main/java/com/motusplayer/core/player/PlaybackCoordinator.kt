package com.motusplayer.core.player

import com.motusplayer.core.model.PlayerEngine
import com.motusplayer.core.model.SleepTimerOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 睡眠定时状态（对 UI 暴露，不含任何 Media3 类型）。
 */
data class SleepTimerState(
    val option: SleepTimerOption = SleepTimerOption.OFF,
    val remainingMs: Long = 0L
) {
    val isActive: Boolean get() = option != SleepTimerOption.OFF
}

/**
 * 跨 Service 与 PlayerViewModel 的播放协调器（singleton）。
 *
 * 职责：
 * - 持有 [sessionPlayer]（[PlayerEngine] → Media3 `Player` 适配器），
 *   供 [MotusPlaybackService] 绑定到 MediaSession——因此**任何内核**（MPV / Media3 / SYSTEM）
 *   都能获得通知栏、锁屏与蓝牙耳机控制；
 * - 管理睡眠定时倒计时与"播完本集暂停"；
 * - 转发媒体通知栏 / 耳机上一首、下一首命令到当前播放会话。
 */
class PlaybackCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 系统媒体控制入口：与内核实现无关，MediaSession 始终绑定这一个实例 */
    val sessionPlayer: EngineSessionPlayer by lazy { EngineSessionPlayer(this) }

    /** 通知栏文案来源，由 PlayerViewModel 在切换媒体时更新 */
    @Volatile
    var nowPlayingTitle: String? = null
        private set

    @Volatile
    var nowPlayingId: String? = null
        private set

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    @Volatile
    var backgroundAudioEnabled: Boolean = true

    @Volatile
    var hasPreviousEpisode: Boolean = false

    @Volatile
    var hasNextEpisode: Boolean = false

    private var onPauseRequested: (() -> Unit)? = null
    private var onNextRequested: (() -> Unit)? = null
    private var onPreviousRequested: (() -> Unit)? = null
    private var sleepJob: Job? = null

    init {
        PlaybackCoordinatorRegistry.register(this)
    }

    fun bindSession(
        engine: PlayerEngine?,
        onPause: () -> Unit,
        onNext: () -> Unit,
        onPrevious: () -> Unit
    ) {
        if (engine == null) {
            clearSession()
            return
        }
        onPauseRequested = onPause
        onNextRequested = onNext
        onPreviousRequested = onPrevious
        sessionPlayer.attach(engine)
    }

    /** 切换媒体时更新通知栏文案（标题与稳定 id），并让适配器重新取快照 */
    fun updateNowPlaying(title: String?, mediaId: String?) {
        nowPlayingTitle = title
        nowPlayingId = mediaId
        sessionPlayer.refresh()
    }

    fun clearSession() {
        sessionPlayer.attach(null)
        nowPlayingTitle = null
        nowPlayingId = null
        onPauseRequested = null
        onNextRequested = null
        onPreviousRequested = null
        hasPreviousEpisode = false
        hasNextEpisode = false
        cancelSleepTimer()
    }

    fun skipNext() {
        onNextRequested?.invoke()
    }

    fun skipPrevious() {
        onPreviousRequested?.invoke()
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepJob?.cancel()
        sleepJob = null
        if (option == SleepTimerOption.OFF) {
            _sleepTimer.value = SleepTimerState(SleepTimerOption.OFF, 0L)
            return
        }
        if (option == SleepTimerOption.END_OF_EPISODE) {
            _sleepTimer.value = SleepTimerState(SleepTimerOption.END_OF_EPISODE, 0L)
            return
        }

        val totalMs = option.minutes * 60_000L
        _sleepTimer.value = SleepTimerState(option, totalMs)
        sleepJob = scope.launch {
            var remaining = totalMs
            while (isActive && remaining > 0L) {
                delay(1_000L)
                remaining = (remaining - 1_000L).coerceAtLeast(0L)
                _sleepTimer.value = SleepTimerState(option, remaining)
            }
            if (isActive) {
                onPauseRequested?.invoke()
                _sleepTimer.value = SleepTimerState(SleepTimerOption.OFF, 0L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimer.value = SleepTimerState(SleepTimerOption.OFF, 0L)
    }

    /** 播完当前集时检查是否触发“播完暂停”睡眠定时 */
    fun consumeEndOfEpisodeSleep(): Boolean {
        if (_sleepTimer.value.option == SleepTimerOption.END_OF_EPISODE) {
            _sleepTimer.value = SleepTimerState(SleepTimerOption.OFF, 0L)
            return true
        }
        return false
    }
}

internal object PlaybackCoordinatorRegistry {
    private val _coordinator = MutableStateFlow<PlaybackCoordinator?>(null)
    val coordinatorFlow: StateFlow<PlaybackCoordinator?> = _coordinator.asStateFlow()
    val instance: PlaybackCoordinator? get() = _coordinator.value

    fun register(coordinator: PlaybackCoordinator) {
        _coordinator.value = coordinator
    }
}
