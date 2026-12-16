package com.motusplayer.core.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * 供 UI / ViewModel 控制 [MotusPlaybackService] 生命周期的轻量门面。
 * 不暴露任何 Media3 类型给调用方（§5.2）。
 */
class PlaybackServiceController(
    private val context: Context,
    private val coordinator: PlaybackCoordinator
) {

    private var controllerFuture: ListenableFuture<MediaController>? = null

    /** 确保 MediaSessionService 已连接（用于响应耳机按键与后台平滑衔接） */
    fun ensureConnected() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, MotusPlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
    }

    /** 应用退到后台且正在播放时，确保前台媒体服务接管音频与通知栏 */
    fun promoteToBackgroundIfPlaying(isPlaying: Boolean) {
        if (!coordinator.backgroundAudioEnabled || !isPlaying) return
        ensureConnected()
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MotusPlaybackService::class.java)
            )
        }
    }

    /** 退出播放页时停止后台服务并释放控制器 */
    fun stop() {
        controllerFuture?.let { future ->
            runCatching { MediaController.releaseFuture(future) }
        }
        controllerFuture = null
        runCatching {
            context.stopService(Intent(context, MotusPlaybackService::class.java))
        }
    }
}
