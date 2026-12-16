package com.motusplayer.core.player

import android.content.Context
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.PlayerEngine
import com.motusplayer.engine.media3.Media3Engine
import com.motusplayer.engine.mpv.MpvAvailability
import com.motusplayer.engine.mpv.MpvEngine

/**
 * 内核工厂（§8.1）。
 *
 * 只有本模块可以 import `engine-*`；UI 一律通过 [PlayerEngine] 抽象使用（§5.2）。
 */
class EngineManager(private val context: Context) {

    /** 当前构建是否具备 libmpv */
    val mpvAvailable: Boolean get() = MpvAvailability.isAvailable

    fun create(
        kind: EngineKind,
        decoder: DecoderMode,
        mpvGpuNext: Boolean = false,
        mpvDeband: Boolean = false,
        mpvInterpolation: Boolean = false
    ): PlayerEngine = when (kind) {
        EngineKind.MEDIA3 -> Media3Engine(context, decoder)
        EngineKind.SYSTEM -> SystemMediaPlayerEngine(context)
        EngineKind.MPV -> if (mpvAvailable) {
            MpvEngine(
                context = context,
                initialDecoderMode = decoder,
                initialGpuNext = mpvGpuNext,
                initialDeband = mpvDeband,
                initialInterpolation = mpvInterpolation
            )
        } else {
            throw IllegalStateException(MpvAvailability.unavailableReason)
        }
    }
}
