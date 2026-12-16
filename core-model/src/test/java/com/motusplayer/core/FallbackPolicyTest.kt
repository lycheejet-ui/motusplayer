package com.motusplayer.core

import com.motusplayer.core.model.EngineErrorKind
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.FallbackAction
import com.motusplayer.core.model.FallbackPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PLAYER_SPEC §8.1 / T-042 — 回退状态机判定。
 */
class FallbackPolicyTest {

    @Test
    fun `Media3 解码失败且 mpv 可用时切换内核`() {
        assertEquals(
            FallbackAction.SWITCH_ENGINE,
            FallbackPolicy.decide(
                current = EngineKind.MEDIA3,
                error = EngineErrorKind.DECODER_INIT_FAILED,
                alreadyTriedOther = false,
                otherEngineAvailable = true
            )
        )
    }

    @Test
    fun `Media3 解码失败但 mpv 不可用时改软解`() {
        assertEquals(
            FallbackAction.RETRY_SOFTWARE,
            FallbackPolicy.decide(
                current = EngineKind.MEDIA3,
                error = EngineErrorKind.DECODER_INIT_FAILED,
                alreadyTriedOther = false,
                otherEngineAvailable = false
            )
        )
    }

    @Test
    fun `已试过另一内核时不再切换`() {
        assertEquals(
            FallbackAction.RETRY_SOFTWARE,
            FallbackPolicy.decide(
                current = EngineKind.MEDIA3,
                error = EngineErrorKind.UNSUPPORTED_FORMAT,
                alreadyTriedOther = true,
                otherEngineAvailable = true
            )
        )
    }

    @Test
    fun `mpv 侧失败且无其他内核时报错`() {
        assertEquals(
            FallbackAction.SHOW_ERROR,
            FallbackPolicy.decide(
                current = EngineKind.MPV,
                error = EngineErrorKind.DECODER_INIT_FAILED,
                alreadyTriedOther = true,
                otherEngineAvailable = false
            )
        )
    }

    @Test
    fun `源读取失败不换内核`() {
        assertEquals(
            FallbackAction.SHOW_ERROR,
            FallbackPolicy.decide(
                current = EngineKind.MEDIA3,
                error = EngineErrorKind.SOURCE_IO,
                alreadyTriedOther = false,
                otherEngineAvailable = true
            )
        )
    }

    @Test
    fun `未知错误不换内核`() {
        assertEquals(
            FallbackAction.SHOW_ERROR,
            FallbackPolicy.decide(
                current = EngineKind.MEDIA3,
                error = EngineErrorKind.UNKNOWN,
                alreadyTriedOther = false,
                otherEngineAvailable = true
            )
        )
    }
}
