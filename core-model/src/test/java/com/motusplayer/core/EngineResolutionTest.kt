package com.motusplayer.core

import com.motusplayer.core.model.AssEffectDetector
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EffectivePrefs
import com.motusplayer.core.model.EngineContext
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.resolveEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAYER_SPEC §8.1 / T-042 — 引擎选择函数。
 */
class EngineResolutionTest {

    private fun prefs(engine: EngineKind? = null) = EffectivePrefs(
        engine = engine,
        decoder = DecoderMode.AUTO,
        speed = 1f,
        audioLang = null,
        subtitleLang = null,
        subtitleDelayMs = 0L,
        audioDelayMs = 0L,
        aspectMode = AspectMode.FIT
    )

    @Test
    fun `显式偏好 Media3 时不被高画质覆盖`() {
        val kind = resolveEngine(
            prefs(EngineKind.MEDIA3),
            EngineContext(userRequestedHighQuality = true, hasAssEffectSubtitle = true)
        )
        assertEquals(EngineKind.MEDIA3, kind)
    }

    @Test
    fun `显式偏好 MPV 且可用时选 MPV`() {
        assertEquals(
            EngineKind.MPV,
            resolveEngine(prefs(EngineKind.MPV), EngineContext(), mpvAvailable = true)
        )
    }

    @Test
    fun `显式偏好 MPV 但内核不可用时回退 Media3`() {
        assertEquals(
            EngineKind.MEDIA3,
            resolveEngine(prefs(EngineKind.MPV), EngineContext(), mpvAvailable = false)
        )
    }

    @Test
    fun `无偏好且高画质模式选 MPV`() {
        assertEquals(
            EngineKind.MPV,
            resolveEngine(prefs(), EngineContext(userRequestedHighQuality = true))
        )
    }

    @Test
    fun `无偏好且含特效字幕选 MPV`() {
        assertEquals(
            EngineKind.MPV,
            resolveEngine(prefs(), EngineContext(hasAssEffectSubtitle = true))
        )
    }

    @Test
    fun `无偏好且无特殊情况默认 Media3`() {
        assertEquals(EngineKind.MEDIA3, resolveEngine(prefs(), EngineContext()))
    }

    @Test
    fun `ASS 特效标签可被识别`() {
        val effectAss = """
            [Script Info]
            ScriptType: v4.00+

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,{\pos(320,240)\fad(200,200)}你好
        """.trimIndent()
        assertTrue(AssEffectDetector.hasEffect(effectAss))
    }

    @Test
    fun `普通 ASS 不被误判为特效`() {
        val plainAss = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,这是一句普通字幕
        """.trimIndent()
        assertFalse(AssEffectDetector.hasEffect(plainAss))
    }

    @Test
    fun `SRT 内容不会被判为 ASS 特效`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            {\an8}这只是 SRT 里的花括号文本
        """.trimIndent()
        assertFalse(AssEffectDetector.hasEffect(srt))
    }

    @Test
    fun `高倍率 p5 以上及 p0 绘图标签也可识别`() {
        val p5Ass = "Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,{\\p5}m 0 0 l 10 10{\\p0}"
        assertTrue(AssEffectDetector.hasEffect(p5Ass))
    }

    @Test
    fun `显式偏好 SYSTEM 时返回 SYSTEM 兼容内核`() {
        assertEquals(
            EngineKind.SYSTEM,
            resolveEngine(prefs(EngineKind.SYSTEM), EngineContext(), mpvAvailable = false)
        )
    }
}
