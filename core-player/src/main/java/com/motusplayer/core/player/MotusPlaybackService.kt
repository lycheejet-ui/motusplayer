package com.motusplayer.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * 后台播放与系统媒体控制服务（Media3 MediaSessionService）。
 *
 * 职责：
 * - 提供通知栏、锁屏卡片与蓝牙耳机 / 线控（播放、暂停、快进、快退、上下集）；
 * - 绑定 [PlaybackCoordinator.sessionPlayer]（内核无关的 Media3 `Player` 适配器），
 *   因此 **MPV / Media3 / SYSTEM 三个内核**都能获得完整的系统媒体控制，
 *   切换内核或重建内核时 MediaSession 不会断开；
 * - 未开启后台播放、或播放器已空闲时，任务移除即停止自身。
 */
class MotusPlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var placeholderPlayer: EngineSessionPlayer? = null
    private var observeJob: Job? = null

    override fun onCreate() {
        super.onCreate()

        // 服务可能早于 Application/Koin 完成初始化被拉起，先放一个空闲适配器占位，
        // 待 coordinator 就绪后立即换成它的 sessionPlayer。
        val initialPlayer = PlaybackCoordinatorRegistry.instance?.sessionPlayer
            ?: EngineSessionPlayer(coordinator = null).also { placeholderPlayer = it }

        val sessionActivity = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            intent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        mediaSession = MediaSession.Builder(this, initialPlayer)
            .apply { sessionActivity?.let { setSessionActivity(it) } }
            .build()

        observeJob = scope.launch {
            PlaybackCoordinatorRegistry.coordinatorFlow
                .filterNotNull()
                .collectLatest { coord ->
                    val target = coord.sessionPlayer
                    if (mediaSession?.player !== target) {
                        mediaSession?.player = target
                    }
                    placeholderPlayer?.let {
                        it.dispose()
                        placeholderPlayer = null
                    }
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val coordinator = PlaybackCoordinatorRegistry.instance
        val player = mediaSession?.player
        val keepPlaying = coordinator?.backgroundAudioEnabled == true &&
            player != null &&
            player.playWhenReady &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED

        if (!keepPlaying) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        observeJob?.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        placeholderPlayer?.dispose()
        placeholderPlayer = null
        scope.cancel()
        super.onDestroy()
    }
}
