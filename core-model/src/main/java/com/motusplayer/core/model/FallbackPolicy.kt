package com.motusplayer.core.model

/**
 * 内核回退状态机（PLAYER_SPEC §8.1）。
 *
 * 抽成纯函数以便单测（T-042）。真正的"记录播放位置 → release → 重建 → 恢复轨道"
 * 由 `:core-player` 的 PlaybackSession 执行。
 */
enum class FallbackAction {
    /** 切到另一个内核（并把原因写入 FilePrefs） */
    SWITCH_ENGINE,

    /** 同内核重试，改用软解 */
    RETRY_SOFTWARE,

    /** 无法自动恢复，向用户报错并提供手动选项 */
    SHOW_ERROR
}

object FallbackPolicy {

    /**
     * @param current 当前正在使用的内核
     * @param error 错误分类
     * @param alreadyTriedOther 本媒体是否已经尝试过另一个内核
     * @param otherEngineAvailable 另一个内核是否可用（如 libmpv 未集成时为 false）
     */
    fun decide(
        current: EngineKind,
        error: EngineErrorKind,
        alreadyTriedOther: Boolean,
        otherEngineAvailable: Boolean
    ): FallbackAction {
        // 非引擎级致命错误（如源读取失败）：换内核没有意义
        if (!error.isEngineFatal) return FallbackAction.SHOW_ERROR

        if (alreadyTriedOther || !otherEngineAvailable) {
            // 另一个内核试过或不可用 → 只能尝试同内核软解
            return if (current == EngineKind.MEDIA3) {
                FallbackAction.RETRY_SOFTWARE
            } else {
                FallbackAction.SHOW_ERROR
            }
        }
        return FallbackAction.SWITCH_ENGINE
    }
}
