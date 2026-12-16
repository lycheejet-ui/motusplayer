// settings — DataStore 全局设置、三层偏好接入、配置导入导出
// 依赖方向：settings → core-model（§5.2）
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.motusplayer.settings"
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

    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    // 配置导入/导出使用 org.json（Android 平台内置），不引入额外 JSON 库

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
