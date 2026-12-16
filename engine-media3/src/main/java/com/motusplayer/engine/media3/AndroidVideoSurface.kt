package com.motusplayer.engine.media3

import android.view.SurfaceView
import com.motusplayer.core.model.VideoSurface

/**
 * [VideoSurface] 的 Android 实现。
 *
 * D-07：视频输出一律使用 SurfaceView（不用 TextureView），以支持 HDR/DV 直通、
 * 帧率匹配与省电。截图改由 PixelCopy 完成（见 [Media3Engine.screenshot]）。
 */
class AndroidVideoSurface(val view: SurfaceView) : VideoSurface {
    override val nativeSurfaceView: Any get() = view
}
