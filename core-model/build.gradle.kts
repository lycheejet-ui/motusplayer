// core-model — 纯 Kotlin，无 Android 依赖（PLAYER_SPEC §5.2 硬约束）
// 所有可测逻辑（偏好解析 / 引擎选择 / 剧集识别 / 续播规则 / 编码检测 / 轨道匹配）都在此模块。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // 仅用于 StateFlow / Flow 契约，属纯 JVM 库，不引入 Android SDK
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Explicit opt-in benchmark, kept out of the unit-test lifecycle.
tasks.register<JavaExec>("benchmarkSubtitles") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.motusplayer.core.SubtitleTimelineBenchmark")
    jvmArgs("-Xms512m", "-Xmx512m")
    providers.gradleProperty("benchmarkProfile").orNull?.let { path ->
        jvmArgs("-XX:StartFlightRecording=filename=$path,settings=profile,dumponexit=true")
    }
}
