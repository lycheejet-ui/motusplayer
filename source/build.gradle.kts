// source — VFS 抽象、本地 SAF、字幕装载
// 依赖方向：source → core-model（§5.2）
//
// V3 决策：产品明确为**纯本地、零网络**。WebDAV / 回环 HTTP / 凭据加密已移除
// （归档于 workspace `_archive/removed-network-*.zip`），故不再声明 okhttp 等网络依赖；
// SMB / SFTP 同样不纳入。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.motusplayer.source"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    api(project(":core-model"))

    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
