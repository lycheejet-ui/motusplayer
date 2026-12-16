// Motus Player v2 — settings.gradle.kts
// 模块划分见 PLAYER_SPEC §5.1；依赖方向见 §5.2

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MotusPlayer"

include(":app")
include(":core-model")
include(":core-player")
include(":engine-media3")
include(":engine-mpv")
include(":source")
include(":library")
include(":settings")
include(":feature-ui")
