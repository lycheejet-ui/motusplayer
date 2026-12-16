package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §8.5 — 续播规则
// 纯函数，需单测。
// ═══════════════════════════════════════════════════════════════════════════

object ResumeRules {

    /** 位置 < 5s 视为未开始 */
    const val MIN_RESUME_MS = 5_000L

    /** 位置 ≥ 95% 时长视为看完 */
    const val FINISHED_RATIO = 0.95f

    /** 剩余 < 30s 视为看完 */
    const val FINISHED_REMAINING_MS = 30_000L

    /** 播放中每 5 秒写一次位置 */
    const val SAVE_INTERVAL_MS = 5_000L

    /**
     * 归一化待保存的位置：小于 [MIN_RESUME_MS] 时保存 0。
     */
    fun positionToSave(positionMs: Long): Long =
        if (positionMs < MIN_RESUME_MS) 0L else positionMs

    /**
     * 是否已看完：位置 ≥ 95% 时长，或剩余 < 30s。
     * 时长未知（<= 0）时恒为 false。
     */
    fun isFinished(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        if (positionMs >= durationMs * FINISHED_RATIO) return true
        return (durationMs - positionMs) < FINISHED_REMAINING_MS
    }

    /**
     * 下次进入时的起始位置：已看完从 0 开始，否则回到上次位置。
     */
    fun startPosition(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        if (isFinished(positionMs, durationMs)) return 0L
        return if (positionMs < MIN_RESUME_MS) 0L else positionMs.coerceAtMost(durationMs)
    }
}
