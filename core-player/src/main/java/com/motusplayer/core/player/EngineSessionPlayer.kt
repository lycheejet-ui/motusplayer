package com.motusplayer.core.player

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.SimpleBasePlayer.MediaItemData
import androidx.media3.common.SimpleBasePlayer.PositionSupplier
import androidx.media3.common.SimpleBasePlayer.State
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.motusplayer.core.model.PlayerEngine
import com.motusplayer.core.model.SeekMode
import com.motusplayer.core.model.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 把平台无关的 [PlayerEngine] 适配成 Media3 的 [Player]，供 [MotusPlaybackService]
 * 的 MediaSession 使用。
 *
 * 存在意义：MediaSession 只认识 Media3 `Player`，而本项目有 MPV / Media3 / SYSTEM 三个内核。
 * 若直接把 ExoPlayer 塞给 MediaSession，使用 MPV 内核时后台播放（通知栏、锁屏、蓝牙耳机、
 * 线控）会整体失效。该适配器让**任何**内核都能驱动同一套系统媒体控制。
 *
 * 设计约束：
 * - 只读取 [PlayerEngine.state] 这一层抽象，不感知具体内核（§5.2）；
 * - 位置用 [PositionSupplier] 惰性求值，避免每帧 `invalidateState()` 造成通知抖动；
 * - 不拥有内核生命周期，内核由 `PlaybackSession` 创建与释放。
 */
@OptIn(UnstableApi::class)
class EngineSessionPlayer(
    private val coordinator: PlaybackCoordinator?
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var engine: PlayerEngine? = null

    private var observeJob: Job? = null
    private var lastSignature: Signature? = null

    /** 只关心会影响通知与传输控制的状态，位置变化交给 [PositionSupplier] */
    private data class Signature(
        val status: Status,
        val durationMs: Long,
        val speed: Float
    )

    /**
     * 切换当前适配的内核。传入 null 表示无播放会话（通知栏应显示为空闲）。
     */
    fun attach(engine: PlayerEngine?) {
        this.engine = engine
        observeJob?.cancel()
        observeJob = null
        lastSignature = null
        if (engine != null) {
            observeJob = scope.launch {
                engine.state.collect { st ->
                    val sig = Signature(st.status, st.durationMs, st.speed)
                    if (sig != lastSignature) {
                        lastSignature = sig
                        invalidateState()
                    }
                }
            }
        }
        invalidateState()
    }

    /** 标题/元数据变化后调用（通知栏文案） */
    fun refresh() = invalidateState()

    /** 服务销毁时释放协程，不触碰内核 */
    fun dispose() {
        observeJob?.cancel()
        observeJob = null
        scope.cancel()
    }

    // ── 状态快照 ────────────────────────────────────────────────────────

    override fun getState(): State {
        val currentEngine = engine
        val playback = currentEngine?.state?.value
        val builder = State.Builder()
            .setAvailableCommands(buildCommands())
            .setPlaybackSuppressionReason(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
            .setPlaybackParameters(PlaybackParameters(playback?.speed ?: 1f))
            .setRepeatMode(Player.REPEAT_MODE_OFF)
            .setShuffleModeEnabled(false)
            .setVolume(1f)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .setMaxSeekToPreviousPositionMs(MAX_SEEK_TO_PREVIOUS_MS)

        if (currentEngine == null || playback == null) {
            return builder
                .setPlaybackState(Player.STATE_IDLE)
                .setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaylist(emptyList())
                .build()
        }

        val durationMs = playback.durationMs
        val seekable = durationMs > 0L
        val mediaId = coordinator?.nowPlayingId ?: DEFAULT_MEDIA_ID
        val title = coordinator?.nowPlayingTitle.orEmpty()

        val item = MediaItemData.Builder(mediaId)
            .setMediaItem(MediaItem.Builder().setMediaId(mediaId).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .setDurationUs(if (seekable) durationMs * 1000L else C.TIME_UNSET)
            .setIsSeekable(seekable)
            .setIsDynamic(false)
            .build()

        builder
            .setPlaylist(listOf(item))
            .setCurrentMediaItemIndex(0)
            .setContentPositionMs(PositionSupplier { engine?.state?.value?.positionMs ?: 0L })
            .setContentBufferedPositionMs(
                PositionSupplier {
                    val st = engine?.state?.value
                    // Buffered position is independent from duration. Reporting
                    // the total duration makes every item look fully buffered,
                    // which breaks notification/remote seek clients for local
                    // files that are still being read or prepared.
                    val buffered = st?.bufferedMs ?: 0L
                    if (buffered > 0L) buffered else (st?.positionMs ?: 0L)
                }
            )
            .setPlaybackState(playback.status.toMedia3State())
            .setPlayWhenReady(
                playback.status.requestsPlayWhenReady(),
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
            )

        if (playback.status == Status.ERROR) {
            builder.setPlayerError(
                PlaybackException(
                    "播放失败",
                    null,
                    PlaybackException.ERROR_CODE_UNSPECIFIED
                )
            )
        }
        return builder.build()
    }

    private fun buildCommands(): Player.Commands {
        val commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_RELEASE
            )
        if (coordinator?.hasNextEpisode == true) {
            commands.add(Player.COMMAND_SEEK_TO_NEXT)
            commands.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (coordinator?.hasPreviousEpisode == true) {
            commands.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            commands.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        return commands.build()
    }

    // ── 传输控制 ────────────────────────────────────────────────────────

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val current = engine ?: return Futures.immediateVoidFuture()
        if (playWhenReady) {
            // 播放结束后再次播放：各内核行为不一致（MPV 内部会 seek 0，Media3 不会），
            // 统一在适配层回到片头，保证通知栏/耳机"播放"键在任何内核下语义一致。
            if (current.state.value.status == Status.ENDED) {
                current.seekTo(0L, SeekMode.EXACT)
            }
            current.play()
        } else {
            current.pause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        // 内核由 PlaybackSession 负责 prepare；此处仅响应系统"准备"指令，不重复装载。
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        engine?.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        dispose()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(
        playbackParameters: PlaybackParameters
    ): ListenableFuture<*> {
        engine?.setSpeed(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> coordinator?.skipNext()

            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> coordinator?.skipPrevious()

            else -> engine?.seekTo(positionMs.coerceAtLeast(0L), SeekMode.EXACT)
        }
        // seek 不改变 status/duration/speed，签名去重会吞掉这次变化，
        // 导致通知栏 / 车机 / 蓝牙的进度停在旧位置。此处显式重建一次快照。
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    private companion object {
        const val DEFAULT_MEDIA_ID = "motus-session"
        const val SEEK_INCREMENT_MS = 10_000L
        const val MAX_SEEK_TO_PREVIOUS_MS = 3_000L
    }
}

/** 内核状态 → Media3 播放状态 */
private fun Status.toMedia3State(): Int = when (this) {
    Status.IDLE, Status.ERROR -> Player.STATE_IDLE
    Status.PREPARING, Status.BUFFERING -> Player.STATE_BUFFERING
    Status.READY, Status.PLAYING, Status.PAUSED -> Player.STATE_READY
    Status.ENDED -> Player.STATE_ENDED
}

/** 该状态下用户意图是否为"播放中"（决定 playWhenReady 与通知栏按钮） */
private fun Status.requestsPlayWhenReady(): Boolean = when (this) {
    Status.PREPARING, Status.BUFFERING, Status.READY, Status.PLAYING -> true
    Status.IDLE, Status.PAUSED, Status.ENDED, Status.ERROR -> false
}
