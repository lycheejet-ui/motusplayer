package com.motusplayer.core.player

import android.view.SurfaceView
import com.motusplayer.core.model.VideoSurface

/**
 * 把 Compose 里的 [SurfaceView] 包装成内核可用的 [VideoSurface]。
 *
 * 放在 core-player 而不是 engine-*，使 UI 层无需 import 任何具体内核（§5.2）。
 */
class SurfaceViewHandle(private val view: SurfaceView) : VideoSurface {
    override val nativeSurfaceView: Any get() = view
}
