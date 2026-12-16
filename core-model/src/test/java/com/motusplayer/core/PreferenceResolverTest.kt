package com.motusplayer.core

import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.FilePrefs
import com.motusplayer.core.model.FolderPrefs
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.resolveEffective
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PLAYER_SPEC §6.4 / T-003 — 三层偏好解析的四种情形。
 */
class PreferenceResolverTest {

    private val global = GlobalSettings(
        engine = null,
        decoder = DecoderMode.AUTO,
        speed = 1.0f,
        audioLang = "zh",
        subtitleLang = "zh-Hans",
        aspectMode = AspectMode.FIT
    )

    @Test
    fun `三层全空时回落到全局默认值`() {
        val result = resolveEffective(file = null, folder = null, global = global)

        assertEquals(null, result.engine)
        assertEquals(DecoderMode.AUTO, result.decoder)
        assertEquals(1.0f, result.speed, 0.0001f)
        assertEquals("zh", result.audioLang)
        assertEquals("zh-Hans", result.subtitleLang)
        assertEquals(AspectMode.FIT, result.aspectMode)
    }

    @Test
    fun `仅全局设置生效`() {
        val customGlobal = global.copy(
            engine = EngineKind.MPV,
            decoder = DecoderMode.SW,
            speed = 1.5f
        )
        val result = resolveEffective(file = null, folder = null, global = customGlobal)

        assertEquals(EngineKind.MPV, result.engine)
        assertEquals(DecoderMode.SW, result.decoder)
        assertEquals(1.5f, result.speed, 0.0001f)
    }

    @Test
    fun `文件夹覆盖全局`() {
        val folder = FolderPrefs(decoder = DecoderMode.HW, speed = 1.25f)
        val result = resolveEffective(file = null, folder = folder, global = global)

        assertEquals(DecoderMode.HW, result.decoder)
        assertEquals(1.25f, result.speed, 0.0001f)
        // 文件夹未覆盖的字段仍来自全局
        assertEquals("zh-Hans", result.subtitleLang)
    }

    @Test
    fun `文件覆盖文件夹与全局`() {
        val folder = FolderPrefs(decoder = DecoderMode.HW, speed = 1.25f)
        val file = FilePrefs(decoder = DecoderMode.SW, aspectMode = AspectMode.FILL)
        val result = resolveEffective(file = file, folder = folder, global = global)

        assertEquals(DecoderMode.SW, result.decoder)      // 文件优先
        assertEquals(1.25f, result.speed, 0.0001f)        // 文件未覆盖 → 文件夹
        assertEquals("zh-Hans", result.subtitleLang)      // 都未覆盖 → 全局
        assertEquals(AspectMode.FILL, result.aspectMode)  // 文件覆盖全局
    }

    @Test
    fun `倍速被收敛到合法区间`() {
        assertEquals(4.0f, resolveEffective(FilePrefs(speed = 99f), null, global).speed, 0.0001f)
        assertEquals(0.25f, resolveEffective(FilePrefs(speed = 0.01f), null, global).speed, 0.0001f)
    }

    @Test
    fun `字幕延迟与音频延迟被收敛到合理区间`() {
        val extreme = FilePrefs(subtitleDelayMs = Long.MAX_VALUE, audioDelayMs = Long.MIN_VALUE)
        val result = resolveEffective(extreme, null, global)
        assertEquals(10_000L, result.subtitleDelayMs)
        assertEquals(-5_000L, result.audioDelayMs)
    }
}
