package com.motusplayer.core

import com.motusplayer.core.model.PlaybackState
import com.motusplayer.core.model.Status
import com.motusplayer.core.model.withoutProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [withoutProgress] 是"高频进度不驱动整页重组"这一优化的核心不变量，
 * 因此对三条不变式逐一固定下来，防止后续被误改回。
 */
class PlaybackStateWithoutProgressTest {

    private fun state(
        status: Status = Status.PLAYING,
        positionMs: Long = 0L,
        bufferedMs: Long = 0L,
        durationMs: Long = 90_000L
    ) = PlaybackState(
        status = status,
        positionMs = positionMs,
        durationMs = durationMs,
        bufferedMs = bufferedMs
    )

    @Test
    fun `strips position and buffered`() {
        val result = state(positionMs = 42_000L, bufferedMs = 60_000L).withoutProgress()

        assertEquals(0L, result.positionMs)
        assertEquals(0L, result.bufferedMs)
    }

    @Test
    fun `keeps every other field untouched`() {
        val input = state(status = Status.PAUSED, positionMs = 42_000L, bufferedMs = 60_000L)
        val result = input.withoutProgress()

        assertEquals(input.status, result.status)
        assertEquals(input.durationMs, result.durationMs)
        assertEquals(input.speed, result.speed, 0f)
        assertEquals(input.videoSize, result.videoSize)
        assertEquals(input.frameRate, result.frameRate)
        assertEquals(input.hdr, result.hdr)
        assertEquals(input.activeDecoderName, result.activeDecoderName)
        assertEquals(input.copy(positionMs = 0L, bufferedMs = 0L), result)
    }

    /**
     * 关键性质：两次仅进度不同的 tick 必须映射到同一个（相等）状态值，
     * 否则 StateFlow 的判等失效，UI 会被迫接收高频更新。
     */
    @Test
    fun `two ticks differing only in progress compare equal after strip`() {
        val first = state(positionMs = 1_000L, bufferedMs = 5_000L).withoutProgress()
        val second = state(positionMs = 2_000L, bufferedMs = 8_000L).withoutProgress()

        assertEquals(first, second)
        // 反证：未剥离时二者不等，说明剥离确实是必需的
        assertTrue(
            state(positionMs = 1_000L, bufferedMs = 5_000L) !=
                state(positionMs = 2_000L, bufferedMs = 8_000L)
        )
    }

    @Test
    fun `is idempotent`() {
        val once = state(positionMs = 3_000L, bufferedMs = 4_000L).withoutProgress()

        assertEquals(once, once.withoutProgress())
        assertSame(once, once.withoutProgress())
    }

    /** 已经归零时返回同一实例，避免每帧产生垃圾对象。 */
    @Test
    fun `returns same instance when progress already zero`() {
        val clean = state(positionMs = 0L, bufferedMs = 0L)

        assertSame(clean, clean.withoutProgress())
    }

    /** 仅有 bufferedMs 变化时同样必须被剥离（缓冲推进会高频更新）。 */
    @Test
    fun `strips buffered even when position is zero`() {
        val result = state(positionMs = 0L, bufferedMs = 12_345L).withoutProgress()

        assertEquals(0L, result.bufferedMs)
        assertNotSame(state(positionMs = 0L, bufferedMs = 12_345L), result)
    }

    /** 播放到 0 位置的真实状态仍应等价于"无进度"状态，不应因归零丢信息。 */
    @Test
    fun `status survives strip so ui still sees pause and ended`() {
        assertEquals(Status.PAUSED, state(status = Status.PAUSED, positionMs = 7L).withoutProgress().status)
        assertEquals(Status.ENDED, state(status = Status.ENDED, positionMs = 90_000L).withoutProgress().status)
        assertEquals(Status.IDLE, state(status = Status.IDLE).withoutProgress().status)
    }
}
