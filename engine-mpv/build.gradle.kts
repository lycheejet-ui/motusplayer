// engine-mpv — PlayerEngine 的 libmpv 实现
//
// 通过 `io.github.abdallahmehiz:mpv-android-lib` 引入预编译原生库：
// libmpv.so + FFmpeg(libavcodec/libavformat/libavfilter...) + libass，
// 仅打包 arm64-v8a（D-05）。MpvEngine 为完整实现，非骨架。
// 若运行时原生库加载失败，MpvAvailability 返回 false，EngineManager 回退 Media3。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.motusplayer.engine.mpv"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    api(project(":core-model"))
    implementation(libs.mpv.android.lib)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
