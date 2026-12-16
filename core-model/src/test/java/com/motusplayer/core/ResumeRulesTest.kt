package com.motusplayer.core

import com.motusplayer.core.model.ResumeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAYER_SPEC §8.5 / T-015 — 续播规则。
 */
class ResumeRulesTest {

    private val duration = 10 * 60 * 1000L   // 600_000ms

    @Test
    fun `小于5秒视为未开始`() {
        assertEquals(0L, ResumeRules.positionToSave(0L))
        assertEquals(0L, ResumeRules.positionToSave(4_999L))
        assertEquals(5_000L, ResumeRules.positionToSave(5_000L))
    }

    @Test
    fun `位置达到九成五视为看完`() {
        // 95% = 570_000
        assertTrue(ResumeRules.isFinished(570_000L, duration))
        assertTrue(ResumeRules.isFinished(600_000L, duration))
        assertFalse(ResumeRules.isFinished(540_000L, duration))   // 90%
    }

    @Test
    fun `剩余不足30秒视为看完`() {
        // 580_000 → 剩余 20s，且未到 95%（570_000 才到）
        assertTrue(ResumeRules.isFinished(580_000L, duration))
        // 560_000 → 剩余 40s，未到 95%
        assertFalse(ResumeRules.isFinished(560_000L, duration))
    }

    @Test
    fun `时长未知时不算看完`() {
        assertFalse(ResumeRules.isFinished(1_000L, -1L))
        assertFalse(ResumeRules.isFinished(1_000L, 0L))
    }

    @Test
    fun `已看完从0开始`() {
        assertEquals(0L, ResumeRules.startPosition(595_000L, duration))
    }

    @Test
    fun `未看完回到上次位置`() {
        assertEquals(120_000L, ResumeRules.startPosition(120_000L, duration))
    }

    @Test
    fun `不足5秒的位置不恢复`() {
        assertEquals(0L, ResumeRules.startPosition(3_000L, duration))
    }

    @Test
    fun `位置超出时长时按看完处理`() {
        // 超出时长必然满足"已看完"，因此从头开始
        assertEquals(0L, ResumeRules.startPosition(duration + 60_000L, duration))
    }

    @Test
    fun `合法位置原样返回`() {
        assertEquals(300_000L, ResumeRules.startPosition(300_000L, duration))
    }
}
