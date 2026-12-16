package com.motusplayer.engine.mpv

/**
 * 原生 libmpv 可用性检测。
 *
 * 通过 `io.github.abdallahmehiz:mpv-android-lib` 提供完整的 `libmpv.so`、FFmpeg、`libass`
 * 与 `subfont.ttf`（覆盖 arm64-v8a 等主流 Android ABI）。
 */
object MpvAvailability {

    val isAvailable: Boolean by lazy {
        runCatching {
            Class.forName("is.xyz.mpv.MPV")
            true
        }.getOrDefault(false)
    }

    const val unavailableReason: String =
        "当前运行环境未能加载 libmpv 原生库，已自动切换回 Media3"
}
