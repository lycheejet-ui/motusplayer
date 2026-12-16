// engine-media3 — PlayerEngine 的 Media3 实现
// 依赖方向：engine-media3 → core-model（§5.2）
// V3 决策：零网络，故不引入 exoplayer-hls / exoplayer-dash 流媒体模块。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.motusplayer.engine.media3"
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

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.common)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
