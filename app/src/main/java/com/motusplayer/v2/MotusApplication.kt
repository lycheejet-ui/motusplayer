package com.motusplayer.v2

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.motusplayer.core.player.AppIoScope
import com.motusplayer.core.player.PlaybackCoordinator
import com.motusplayer.core.player.PlaybackServiceController
import com.motusplayer.library.MediaRepository
import com.motusplayer.library.PrefsRepository
import com.motusplayer.settings.SettingsRepository
import com.motusplayer.library.SubtitleFacade
import com.motusplayer.ui.home.HomeViewModel
import com.motusplayer.ui.player.PlayerViewModel
import com.motusplayer.ui.settings.SettingsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * Motus Player v2 Application。
 *
 * DI 装配只发生在 app 模块（§5.2）。本项目按 D-09 选择 **Koin**
 * （规格允许 Hilt 或 Koin 二选一），理由见 docs/V2_NOTES.md。
 */
class MotusApplication : Application(), ImageLoaderFactory {

    /**
     * LIB-02 缩略图：Coil 默认无法解码视频帧，必须显式注册 VideoFrameDecoder，
     * 否则列表封面全黑。
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MotusApplication)
            modules(appModule)
        }
    }
}

val appModule = module {

    // ── 数据层与播放协调 ───────────────────────────────────────
    single { SettingsRepository(androidContext()) }
    single { MediaRepository(androidContext()) }
    single { PrefsRepository(androidContext()) }
    single { SubtitleFacade(androidContext()) }
    single(createdAtStart = true) { PlaybackCoordinator() }
    single { PlaybackServiceController(androidContext(), get()) }
    single { AppIoScope() }

    // ── ViewModel ─────────────────────────────────────────────
    factory { HomeViewModel(get(), get(), get()) }
    factory { PlayerViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
    factory { SettingsViewModel(get()) }
}
